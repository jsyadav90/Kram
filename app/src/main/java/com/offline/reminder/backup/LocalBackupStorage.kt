package com.offline.reminder.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class LocalBackupEnvelope(
    val formatVersion: Int = 1,
    val manifest: BackupKeyManifest,
    val archive: BackupArchive
)

data class LocalBackupDocument(
    val uri: Uri,
    val name: String,
    val lastModified: Long
)

object LocalBackupStorage {
    const val BACKUP_FILE_PREFIX = "MyTick-backup-"
    private const val BACKUP_FOLDER_NAME = "MyTick"
    private const val BACKUP_MIME_TYPE = "application/json"
    private const val FORMAT_VERSION = 1
    private const val MAX_BACKUP_FILE_BYTES = 80 * 1024 * 1024
    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = false
    }

    fun persistSelectedFolder(context: Context, result: Intent): Uri {
        val treeUri = result.data ?: throw IOException("No folder was selected.")
        val grantFlags = result.flags and
            (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        require(
            grantFlags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0 &&
                grantFlags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION != 0
        ) { "MyTick needs read and write access to the selected backup folder." }
        context.contentResolver.takePersistableUriPermission(treeUri, grantFlags)
        return treeUri
    }

    fun findBackupFolder(context: Context, treeUri: Uri): Uri? {
        val root = rootDocumentUri(treeUri)
        if (documentName(context, root).equals(BACKUP_FOLDER_NAME, ignoreCase = true)) return root
        return childDocuments(context, treeUri, root)
            .firstOrNull { (name, _, mimeType, _) ->
                name.equals(BACKUP_FOLDER_NAME, ignoreCase = true) &&
                    mimeType == DocumentsContract.Document.MIME_TYPE_DIR
            }
            ?.let { (_, documentId, _, _) -> documentUri(treeUri, documentId) }
    }

    fun getOrCreateBackupFolder(context: Context, treeUri: Uri): Uri {
        findBackupFolder(context, treeUri)?.let { return it }
        val root = rootDocumentUri(treeUri)
        return DocumentsContract.createDocument(
            context.contentResolver,
            root,
            DocumentsContract.Document.MIME_TYPE_DIR,
            BACKUP_FOLDER_NAME
        ) ?: throw IOException("Could not create the MyTick backup folder in the selected location.")
    }

    fun listBackups(context: Context, treeUri: Uri): List<LocalBackupDocument> {
        val folder = findBackupFolder(context, treeUri) ?: return emptyList()
        return childDocuments(context, treeUri, folder)
            .filter { (name, _, mimeType, _) ->
                name.startsWith(BACKUP_FILE_PREFIX) &&
                    name.endsWith(".json", ignoreCase = true) &&
                    mimeType != DocumentsContract.Document.MIME_TYPE_DIR
            }
            .map { (name, documentId, _, lastModified) ->
                LocalBackupDocument(documentUri(treeUri, documentId), name, lastModified)
            }
            .sortedWith(compareByDescending<LocalBackupDocument> { it.lastModified }.thenByDescending { it.name })
    }

    fun encode(manifest: BackupKeyManifest, archive: BackupArchive): String {
        require(manifest.keyId == archive.keyId) { "Backup key metadata does not match the archive." }
        return json.encodeToString(LocalBackupEnvelope(manifest = manifest, archive = archive))
    }

    fun decode(value: String): LocalBackupEnvelope {
        val envelope = try {
            json.decodeFromString<LocalBackupEnvelope>(value)
        } catch (failure: SerializationException) {
            throw IOException("The selected file is not a valid MyTick backup.", failure)
        }
        require(envelope.formatVersion == FORMAT_VERSION) { "This local backup version is not supported." }
        require(envelope.manifest.keyId == envelope.archive.keyId) {
            "The backup key metadata does not match the archive."
        }
        require(envelope.archive.reminderCount >= 0) { "The backup reminder count is invalid." }
        return envelope
    }

    fun read(context: Context, documentUri: Uri): LocalBackupEnvelope {
        val bytes = context.contentResolver.openInputStream(documentUri)?.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                if (total > MAX_BACKUP_FILE_BYTES) throw IOException("The selected backup file is too large.")
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        } ?: throw IOException("The selected backup file could not be opened.")
        return try {
            decode(bytes.toString(Charsets.UTF_8))
        } finally {
            bytes.fill(0)
        }
    }

    fun write(
        context: Context,
        treeUri: Uri,
        manifest: BackupKeyManifest,
        archive: BackupArchive,
        masterKey: ByteArray
    ): Long {
        val folder = getOrCreateBackupFolder(context, treeUri)
        val name = "$BACKUP_FILE_PREFIX${archive.createdAt}-${archive.backupId}.json"
        val documentUri = DocumentsContract.createDocument(
            context.contentResolver,
            folder,
            BACKUP_MIME_TYPE,
            name
        ) ?: throw IOException("Could not create a backup file in the selected folder.")
        val contents = encode(manifest, archive).toByteArray(Charsets.UTF_8)
        try {
            context.contentResolver.openOutputStream(documentUri, "wt")?.use { output ->
                output.write(contents)
                output.flush()
            } ?: throw IOException("The selected folder does not allow writing backup files.")

            val verified = read(context, documentUri)
            require(verified.archive.backupId == archive.backupId) {
                "The saved backup did not match the data that was written."
            }
            val payload = BackupCrypto.decryptArchive(verified.archive, masterKey)
            require(payload.reminders.size == archive.reminderCount) {
                "The saved backup failed its integrity check."
            }
        } catch (failure: Exception) {
            try {
                DocumentsContract.deleteDocument(context.contentResolver, documentUri)
            } catch (cleanupFailure: Exception) {
                failure.addSuppressed(cleanupFailure)
            }
            throw failure
        } finally {
            contents.fill(0)
        }

        listBackups(context, treeUri)
            .filter { it.uri != documentUri }
            .forEach { oldBackup ->
                if (!DocumentsContract.deleteDocument(context.contentResolver, oldBackup.uri)) {
                    throw IOException("The new backup was verified, but an older backup file could not be replaced.")
                }
            }
        return contents.size.toLong()
    }

    private fun rootDocumentUri(treeUri: Uri): Uri =
        documentUri(treeUri, DocumentsContract.getTreeDocumentId(treeUri))

    private fun documentUri(treeUri: Uri, documentId: String): Uri =
        DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)

    private fun documentName(context: Context, uri: Uri): String? =
        context.contentResolver.query(
            uri,
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }

    private fun childDocuments(
        context: Context,
        treeUri: Uri,
        parentUri: Uri
    ): List<ChildDocument> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
            treeUri,
            DocumentsContract.getDocumentId(parentUri)
        )
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        val cursor = context.contentResolver.query(childrenUri, projection, null, null, null)
            ?: throw IOException("Could not read the selected backup folder.")
        return cursor.use {
            buildList {
                while (it.moveToNext()) {
                    add(
                        ChildDocument(
                            name = it.getString(1),
                            documentId = it.getString(0),
                            mimeType = it.getString(2),
                            lastModified = if (it.isNull(3)) 0L else it.getLong(3)
                        )
                    )
                }
            }
        }
    }

    private data class ChildDocument(
        val name: String,
        val documentId: String,
        val mimeType: String,
        val lastModified: Long
    )
}
