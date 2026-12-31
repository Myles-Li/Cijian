# 第三方内容

## egg rolls 日语词库

词库由 **egg rolls（5mdld）** 制作，来自 [anki-jlpt-decks](https://github.com/5mdld/anki-jlpt-decks)。

| 词间 2.0.0 随附内容 | 上游正式版 | 对应提交 |
|---|---|---|
| 当前词库，共 11,055 条 | [26.12.22_5 · v4](https://github.com/5mdld/anki-jlpt-decks/releases/tag/26.12.22_5) | [`2daa35b4464277b07983223653277524095f8d0c`](https://github.com/5mdld/anki-jlpt-decks/commit/2daa35b4464277b07983223653277524095f8d0c) |
| 供旧记录查阅的 221 条归档 | [26.11.20 · v3.5](https://github.com/5mdld/anki-jlpt-decks/releases/tag/26.11.20) | [`bfcaf2f3829b6aef38bf4eff967f974bf32b2dc2`](https://github.com/5mdld/anki-jlpt-decks/commit/bfcaf2f3829b6aef38bf4eff967f974bf32b2dc2) |

原始词表、转换后的词库和旧词归档采用 [知识共享署名－非商业性使用 4.0 国际许可（CC BY-NC 4.0）](https://creativecommons.org/licenses/by-nc/4.0/)。依此许可分享或改编时，请保留作者、出处和许可链接，说明所做修改，并遵守非商业性使用限制。详见[随附的许可全文](data/upstream/LICENSE)。应用代码的授权与词库许可各自独立。

词间将 Anki 的制表符分隔文本转换为 SQLite，去掉词头中的行内假名标注、显示用 HTML 和声音标记，保留独立读音、原词性、音型、简繁中文释义和第一条例句及其中文译文。旧版移出的词条按原 ID 单独归档，便于查阅和恢复旧学习记录。应用未打包牌组音频，朗读使用 Android 设备上的语音引擎。切换界面语言不会更换中文释义。

可查阅[固定版本信息](data/upstream/source.json)、[旧词归档](data/upstream/retired.json)和[转换说明与文件摘要](app/src/main/assets/deck-provenance.json)。用户可以选择从同一上游项目获取[词库更新](docs/词库更新.md)，或导入词间签名的离线更新包。应用在本机记录安装的词库版本。

## Gradle Wrapper

项目使用 Gradle 8.11.1 生成的 Gradle Wrapper，供构建时使用。仓库保留 [Apache License 2.0 许可全文](gradle/wrapper/LICENSE-GRADLE-WRAPPER.txt)。

Gradle 从 `settings.gradle` 指定的仓库下载 Android 构建依赖。项目未将这些依赖的源代码复制到仓库中。
