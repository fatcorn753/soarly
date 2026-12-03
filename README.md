# Soarly

上昇気流をつかんで飛ぶ、のんびりグライダーゲーム(Android)。個人制作・友人向け配布。

- 草原〜雪のアルプスまで 9 ステージ、フリーフライト、実在グライダー 6 機(SGS 2-33、ASK 13、ASK 21、Discus 2、ASG 29、Eta)の格納庫。性能値はおおよその公表値
- 離陸はウィンチ曳航。ピッチで曳航速度を保ち、好きな高さで「離脱」を押す。速すぎる・遅すぎるとワイヤーが外れ、ステージ 3 以降はまれに索切れも起きる
- 上昇気流は風下へ流れ、寿命で消えて別の場所に生まれ直す。上には積雲ができる
- 着陸前の高度調整にスポイラー(ブレーキボタン、押している間だけ開く)
- Kotlin + Jetpack Compose の Canvas 描画。外部依存は Compose の foundation だけ
- 進行状況は端末内に保存。アカウント・通信なし

## ビルド

JDK 17 以上と Android SDK が必要です。

```bash
./gradlew :app:assembleDebug     # デバッグ版
./gradlew :app:assembleRelease   # 署名付き(下記)
```

リリース署名は `~/.android-keys/soarly.properties`(`storeFile` / `storePassword` / `keyAlias` / `keyPassword`)を読みます。無ければ未署名の APK ができます。鍵はリポジトリに含めません。

## 構成

`Data.kt`(機体・ステージ) / `World.kt`(地形・気流) / `Sim.kt`(物理) / `Render.kt`(描画・HUD) / `MainActivity.kt`(画面) / `Save.kt`(保存)

## ライセンス

MIT(`LICENSE` を参照)。実在の機体名は識別のために使っており、各権利者とは無関係です。
