### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If this plugin saves you time, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## CJK Plugin 1.0.6

### Fixed
- **Pinyin**: Picking a word for the first part of what you typed keeps the rest.
- **Romaji**: Letters after a group the plugin does not know are converted again, and `honn` gives one ん.
- **Unfinished letters**: Enter and picking kana keep the letters you are still typing.
- **Backspace**: At the start of the text being composed it no longer deletes other text.

### Maintenance
- **Checked pull requests**: Unit tests and a debug build now run on every pull request.

### Download by Architecture

| Architecture | File | For |
|:---|:---|:---|
| arm64-v8a | `cjk_plugin-arm64-v8a.apk` | Current phones and tablets |
| armeabi-v7a | `cjk_plugin-armeabi-v7a.apk` | Older 32-bit phones |
| x86_64 | `cjk_plugin-x86_64.apk` | Emulators and x86 devices |
| x86 | `cjk_plugin-x86.apk` | Older 32-bit x86 devices |

Import it in LeanType under `Settings → Plugins`.
