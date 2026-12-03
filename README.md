# Muse Duo

A small Android app that does one thing: open the Muse web app (muse.ai) with two tabs, **Main** and **Sub**, so you can switch between two Muse accounts without logging in and out.

This is an unofficial personal tool. It is not an official Muse app, and it is not affiliated with Muse or Meta.

## Features

- Opens muse.ai immediately on launch. No address bar, no tab management, no browser clutter.
- Two tabs at the top: **Main** and **Sub**, one per Muse account.
- The two tabs have completely separate login sessions. Logging into one never logs out the other.
  - How the separation works: each tab runs in its own Android process, and each process uses a different WebView data directory (`WebView.setDataDirectorySuffix`). Cookies and localStorage are stored separately.
- The User-Agent is set to a regular Chrome mobile string, with the WebView markers removed. This keeps Google sign-in from rejecting the browser as "not secure" in most cases.
- File upload (attachments) is supported.

## Verified

Tested on a Pixel 8a (real device):

- Google sign-in passed in both tabs (no `disallowed_useragent` block).
- After signing into the Sub tab and switching back, the Main tab was still signed in as the main account.
- Both sessions stayed separate across tab switches.

Other devices and Android versions are untested.

## Install

1. Download the APK from [Releases](https://github.com/koktournament/muse-duo/releases).
2. Open the APK. If Android asks about installing unknown apps, allow it for the app you opened the file with.
3. Open Muse Duo and sign in once in each tab with your own accounts.

There is no Play Store version.

## Security note

Sign-in happens inside the WebView, with your own Google / Muse account, entered by you. The app itself does not store or send your password anywhere.

That said, entering a Google password inside an app made by someone else is something to be careful about in general. The full source is published in this repository for that reason: read it, and build it yourself if you prefer. Build instructions are below.

## Build

No Gradle. With JDK 21 and the Android SDK (platforms;android-34, build-tools;35.0.0), `build.sh` runs the manual chain: aapt2 → javac → d8 → zipalign → apksigner.

You need your own signing key. Passwords are passed as environment variables, never written into the script.

```sh
export ANDROID_HOME=/path/to/android-sdk
export JAVA_HOME=/path/to/jdk21   # optional
keytool -genkeypair -keystore release.keystore -alias muse-duo \
  -keyalg RSA -keysize 2048 -validity 10000
KEYSTORE=release.keystore KEYSTORE_PASS='your-password' ./build.sh
```

Package name: `com.yudetaro.musesenbura`

## License

MIT License. See LICENSE.

---

## 日本語

Muse の Web 版 (muse.ai) を開くためだけの Android アプリ。本垢とサブ垢をタブで切り替える。

これは個人が自分のために作った非公式ツールで、Muse の公式アプリではない。Muse および Meta とは関係がない。

### 機能

- 起動すると muse.ai がそのまま表示される。アドレスバーやタブ管理のようなブラウザの UI はない
- 上部のタブ「Main」「Sub」でアカウントを切り替える
- タブごとにログインセッションが完全に分かれている。片方でログインしても、もう片方はログアウトしない
  - 分離の仕組み: タブごとに別プロセスで動かし、WebView のデータ保存先 (setDataDirectorySuffix) も分けている。Cookie も localStorage も別々になる
- User-Agent を通常の Chrome モバイルに寄せてある。Pixel 8a の実機で、本垢・サブ垢の両方で Google ログインが通ること、タブを切り替えて戻ってもセッションが保持されることを確認済み

### インストール

1. [Releases](https://github.com/koktournament/muse-duo/releases) から APK をダウンロードする
2. APK を開く。「提供元不明アプリ」の許可を求められたら、ファイルを開いたアプリにインストールを許可する
3. 初回だけ、各タブで自分のアカウントでログインする

### セキュリティについて

ログインは WebView の中で、自分の Google アカウント / Muse アカウントを使って自分で行う。このアプリ自体はパスワードを保存も送信もしない。

とはいえ、他人の作ったアプリの中で Google のパスワードを入れるのは本来慎重であるべき行為。このリポジトリでソースを全部公開しているのはそのためで、心配な人はソースを読んで、自分でビルドして使ってほしい。ビルド手順は上の英語版にある。

### ライセンス

MIT License。詳細は LICENSE を参照。
