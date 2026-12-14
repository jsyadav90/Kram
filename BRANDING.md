# Taskora branding

## Change app name

Edit `app/src/main/res/values/branding.xml`:

```xml
<string name="app_name">New Name</string>
```

The manifest and Home header both read `@string/app_name`, so no code edits are required.

## Change launcher icon

The adaptive icon references centralized aliases in `branding.xml`:

```xml
<item name="app_icon_background" type="drawable">@drawable/new_background</item>
<item name="app_icon_foreground" type="drawable">@drawable/new_foreground</item>
<item name="app_icon_monochrome" type="drawable">@drawable/new_monochrome</item>
```

Place the new PNG assets in `app/src/main/res/drawable-nodpi`, then update only the three alias targets above.

For a complete new icon package, keep these asset roles:

- Background: full 1024x1024 PNG
- Foreground: transparent 1024x1024 PNG
- Monochrome: 1024x1024 single-color PNG

The adaptive icon files are:

- `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`
- `app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml`

They should not need changes when only the icon package changes.

## Validate branding changes

```powershell
.\gradlew.bat assembleDebug
.\gradlew.bat lintRelease
.\gradlew.bat assembleRelease
```
