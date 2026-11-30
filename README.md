# 共存包安装器

在 Android 手机上选择一个已安装应用或本地单体 APK，生成并保存可以与原版同时安装的独立 APK。生成过程在手机本地完成，工具没有联网权限。

## 使用

1. 从 [GitHub Releases](https://github.com/th2006464/apk-coexist-installer/releases/latest) 下载并安装 `apk-coexist-installer.apk`。需要 Android 8.0 或更高版本。
2. 打开工具，点击「选择已安装应用」或「从文件选择 APK」。
3. 生成成功后，点击「直接安装」并按 Android 系统提示确认。首次使用时，系统可能要求允许此来源安装应用。也可以点击「保存共存版 APK」导出文件。
4. 在支持的应用中，原版和共存版拥有独立的应用数据。在共存版登录第二个账号即可。

## 兼容范围

工具在应用包名后加上 `.coexist`，调整清单里的组件类名、Provider authority 和应用自定义权限，同步更改资源表里的应用包名，然后用本机 Android Keystore 中的密钥重新签名。应用代码及资源条目的 ID 和内容保持原样。对包名、Provider authority 或安装签名有运行时依赖的应用可能无法启动，或出现登录、推送等功能异常。淘宝和盒马的完整启动和登录仍需验证。

首版支持单体 APK。拆分包（包括许多商店安装的应用）、共享 UID 应用以及以资源引用声明 Provider authority 的应用会被拒绝。重新生成同一应用时使用相同的包名和本机密钥，可按 Android 更新规则覆盖之前的共存版。清除工具数据或卸载工具可能丢失用于升级共存版的签名密钥。共存版从空白数据开始，两个版本的账号需要分别登录。

## 构建

需要 JDK 17 或更高版本、Android SDK Platform 35 和 Build Tools 35.0.0。设置 `ANDROID_SDK_ROOT` 后运行 `./scripts/build-apk.sh`。脚本会校验构建依赖的 SHA-256，并用自建样例测试改包、签名和对齐。生成文件位于 `build/apk-coexist-installer.apk`。

默认使用本地调试密钥。发布构建可设置 `COEXIST_KEYSTORE` 和 `COEXIST_KEYPASS_FILE`，对应 PKCS12 密钥库（别名 `coexist-release`）和密码文件的路径。
