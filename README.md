# Ugoki2D

2Dアニメーションエンジン - Live2D CubismのようなAndroidネイティブアプリ

## 概要

Ugoki2Dは、2Dイラストにメッシュ変形・パラメータ制御でアニメーションを付けるためのAndroidアプリです。

## 機能と開発ロードマップ

### 現在のアプリ
- Android / Kotlin、OpenGL ES 2.0による描画
- 画像1枚の読み込み、三角形メッシュの頂点編集
- 10種の基本パラメータとスライダー
- パラメータのキーフレーム、タイムライン再生
- プロジェクト保存・読み込み、アニメーションJSON書き出し
- VTuberカメラ画面（顔検出は未接続で、現在は動きのシミュレーション）

### Cubism相当を目指す独自実装ロードマップ
1. **モデルデータ基盤（実装開始）** — パーツ、複数Drawable、描画順、マスク参照、パラメータ、変形キーフォーム、ワープデフォーマを表現する `ModelDocument` と独自JSON形式を追加。現行の編集画面はまだ単一メッシュ描画です。
2. **モデル編集** — 複数パーツ・Drawableの描画、階層編集、マスク、テクスチャアトラスをUIから管理。
3. **変形編集** — ワープ／アートメッシュデフォーマの編集、親子変形、パラメータ別の変形キー。
4. **アニメーション・物理** — 時間軸キーフレーム、ブレンド、物理演算、表情・ポーズ管理。
5. **入出力と実運用** — モデルのインポート／エクスポート、顔トラッキング、再生ランタイム。

このプロジェクトは独立した実装です。Live2D Cubismのコードや素材、非公開モデル形式を移植するものではなく、Cubismとのファイル互換性も現時点ではありません。

## 技術スタック

| 項目 | 技術 |
|------|------|
| 言語 | Kotlin |
| UI | Android Native |
| 描画 | OpenGL ES 2.0 (GLSL) |
| ビルド | Gradle (Kotlin DSL) |
| CI/CD | GitHub Actions |
| 最小API | Android 7.0 (API 24) |

## ビルドとリリース署名

```bash
# Debug APK
./gradlew assembleDebug

# ローカルのReleaseビルド（署名なし）
./gradlew assembleRelease
```

`main`へのpushと`v*`タグのpushでは、GitHub ActionsがRelease APKをビルドし、毎回署名を検証してArtifactに保存します。タグpush時はGitHub ReleaseにもAPKを公開します。PR用CIではDebug APKのみを作り、未署名Release APKは公開しません。

リリース署名は、安定した同一の秘密鍵をGitHub Actions Secretsに登録して使います。署名鍵をビルドごとに作り直すとアプリ更新ができなくなるためです。初回のみ安全な端末でPKCS#12鍵を作成し、次のSecretsをリポジトリの **Settings → Secrets and variables → Actions** に登録してください。

- `ANDROID_RELEASE_KEYSTORE_BASE64`: PKCS#12ファイルをBase64化した値
- `ANDROID_RELEASE_KEYSTORE_PASSWORD`: PKCS#12のパスワード

鍵の生成例（秘密鍵とPKCS#12はリポジトリに追加しないでください）:

```bash
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:3072 -out release-key.pem
openssl req -new -x509 -key release-key.pem -sha256 -days 10000 \
  -out release-cert.pem -subj "/CN=Ugoki2D Release/"
openssl pkcs12 -export -inkey release-key.pem -in release-cert.pem \
  -name ugoki2d -out release.p12
base64 < release.p12 | tr -d '\n'
```

生成したBase64出力とPKCS#12パスワードを上記Secretsに設定します。WorkflowはOpenSSLでPKCS#12から署名素材を取り出して変換し、AndroidのAPK v1/v2/v3署名自体は`apksigner`で実行・検証します。APK署名にOpenSSL単体は使えません。

## ライセンス

MIT
