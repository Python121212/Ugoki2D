# Ugoki2D

2Dアニメーションエンジン - Live2D CubismのようなAndroidネイティブアプリ

## 概要

Ugoki2Dは、2Dイラストにメッシュ変形・パラメータ制御でアニメーションを付けるためのAndroidアプリです。

## 機能（開発ロードマップ）

### Phase 1 — 基盤 ✅
- [x] Androidネイティブプロジェクト構成 (Kotlin)
- [x] OpenGL ES 2.0 描画エンジン
- [x] メッシュグリッド表示
- [x] タッチ操作でメッシュ変形
- [x] テクスチャ描画

### Phase 2 — メッシュ変形（核心） ✅
- [x] 画像のインポート（フォトピッカー）
- [x] 三角ポリゴンメッシュ分割（GL_TRIANGLES）
- [x] 頂点のタッチ選択・ドラッグ移動
- [x] 頂点表示（シアン点・選択時イエロー）
- [x] ワイヤーフレーム表示
- [x] 編集モード切替UI

### Phase 3 — パラメータシステム
- [ ] パラメータ定義（目の開閉、口の形、顔の向き等）
- [ ] パラメータ値に応じた頂点位置の補間
- [ ] スライダーUIでのリアルタイム制御

### Phase 4 — デフォーマ・アニメーション
- [ ] ワープデフォーマ
- [ ] キーフレームアニメーション
- [ ] タイムラインUI

### Phase 5 — エクスポート・拡張
- [ ] プロジェクト保存/読み込み
- [ ] アニメーションエクスポート
- [ ] カメラトラッキング連携

## 技術スタック

| 項目 | 技術 |
|------|------|
| 言語 | Kotlin |
| UI | Android Native |
| 描画 | OpenGL ES 2.0 (GLSL) |
| ビルド | Gradle (Kotlin DSL) |
| CI/CD | GitHub Actions |
| 最小API | Android 7.0 (API 24) |

## ビルド

```bash
# Debug APK
./gradlew assembleDebug

# Release APK (署名設定必要)
./gradlew assembleRelease
```

## ライセンス

MIT
