# Third party notices

## Compose UI dependencies

- COUI-Kit 0.0.1-alpha24 (`io.github.itoseo:coui`): MPL-2.0. https://github.com/ItosEO/COUI-Kit
- AndroidX Jetpack Compose / Material 3 / Activity / Lifecycle: Apache-2.0, Android Open Source Project. https://developer.android.com/jetpack/androidx
- Kotlin and kotlinx.serialization: Apache-2.0, JetBrains and contributors. https://github.com/JetBrains/kotlin
- MaterialKolor 6 / Material Color Utilities (theme palette generation): Apache-2.0. https://github.com/jordond/MaterialKolor and https://github.com/material-foundation/material-color-utilities

These libraries are used as Gradle dependencies. KernelSU manager source is not copied into this app.
Apache-2.0 license: https://www.apache.org/licenses/LICENSE-2.0

## Archive reading

- Apache Commons Compress 1.28.0 and its Apache Commons IO / Codec / Lang dependencies: Apache-2.0, The Apache Software Foundation. https://commons.apache.org/proper/commons-compress/

Used to read ZIP/ZIP64 directories and entries from an already authorized seekable file descriptor, without reopening a filesystem path.

## Bundled DSU-Permissive tool

The APK includes the upstream DSU-Permissive 0.7.0 Android flasher release asset unchanged as an asset.
Its SHA-256 is pinned in the wrapper and checked before use. The bundle embeds loader/kernel-module
components marked GPL-2.0-only and a Magisk `magiskboot` binary under GPL-3.0; corresponding license
texts are included in this repository and in the APK license assets. Source is available at the upstream projects below.
Source and limitations: https://github.com/yangFenTuoZi/DSU-Permissive
Magisk source: https://github.com/topjohnwu/Magisk
Flashing uses the bundle's explicit `--flash` path only after a separate in-app confirmation. The
manager does not reboot the device.

## XZY-01/DSUManager

`SuperImage.java` derives from XZY-01/DSUManager at commit
`b1a787c580a302db1e29b8557e93701a20be7fbe`:
https://github.com/XZY-01/DSUManager/blob/b1a787c580a302db1e29b8557e93701a20be7fbe/app/src/com/dsh/dsumanager/SuperImage.java

Modified for Elysia: package integration, partition allowlist, strict sparse validation,
LP checksums and bounds checks, and rejection of ambiguous partition sets.

MIT License

Copyright (c) 2026 XZY / 大肥鱼

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

## Gradle wrapper

The generated Gradle wrapper scripts and jar are licensed under Apache-2.0;
their upstream license is https://www.apache.org/licenses/LICENSE-2.0.
