# MyTick branding

## Change app name

Edit `app/src/main/res/values/branding.xml`:

```xml
<string name="app_name">New Name</string>
```

The manifest and Home header both read `@string/app_name`, so no code edits are required.

## Change launcher icon

The adaptive icon references centralized background and foreground aliases in `branding.xml`:

```xml
<item name="app_icon_background" type="drawable">@drawable/new_background</item>
<item name="app_icon_foreground" type="drawable">@drawable/new_foreground</item>
```

Place optimized PNG assets in `app/src/main/res/drawable-nodpi`, then update the two alias targets above. An optional monochrome layer can be added for themed launcher icons.

For a complete new icon package, keep these asset roles:

- Background: vector or small solid-color asset
- Foreground: transparent PNG sized for launcher display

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
