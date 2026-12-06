# Agent Instructions

## Windows Device Deployment

- When asked to push, install, or test this app on a device, use Windows-side ADB. The Android device is attached to the Windows host; the WSL Linux ADB does not see its USB devices.
- Resolve a working Windows `adb.exe` from `PATH`, the installed Android SDK, or `%LOCALAPPDATA%\Temp\opencode\heybox-adb\platform-tools\adb.exe` (the working ADB found in this environment). Validate it with `adb version` before use. In the current environment, `PATH` resolves to `C:\Windows\System32\adb.exe`, which exits with `0xC0000135`; do not treat that binary as usable. The usual `%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe` path was absent when checked.
- Use Windows PowerShell for device discovery and installation. Run `adb devices -l` and require the target device to show state `device`; handle `unauthorized` or `offline` explicitly. Do not use the empty WSL `adb devices` result as the host-device status.
- Build in WSL if needed, then install the generated APK through its Windows UNC path:

  ```powershell
  $adb = 'C:\path\to\working\platform-tools\adb.exe'
  $apk = '\\wsl.localhost\Ubuntu-26.04\home\elysia\多系统dsu\app\build\outputs\apk\debug\app-debug.apk'
  & $adb devices -l
  & $adb install -r $apk
  ```

- If multiple devices are attached, select the intended serial with `adb -s SERIAL ...`. Verify installation with `adb shell pm path dev.multisystem.client`.
- `adb install -r` is the default because it preserves app data when the signing identity is compatible. If installation fails due to signature mismatch or downgrade, do not uninstall or erase app data automatically; report the blocker and ask first.
- If no Windows-side device is available or authorized, ask the user to connect/authorize it. Never claim a push/install succeeded without a successful ADB result.
- `am instrument` starts and stops the target app process. Never run it, replace the APK, or stop the app while an installation is active. Keep installation UI closed during instrumentation; a test finishing can kill a user-started install. Use read-only ADB inspection while the user installs.
