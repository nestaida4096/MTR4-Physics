# MTR4-Physics

Minecraft Transit Railway 4向けの車両物理・走行音拡張アドオン。

## 対応環境・開発ルール

- **対応ローダー／Minecraftバージョン：Fabric 1.20.1のみ。**
- Forge、NeoForge、他のMinecraftバージョンへの移植・互換対応は行わない。
- **作業ブランチは `main` のみ。**
- 機能開発、修正、ドキュメント更新、検証結果はすべて `main` に直接反映する。
- featureブランチ、releaseブランチ等の追加ブランチを作成しない。
- MTR依存はFabric 1.20.1向けMTR 4.0.5に固定する。

## 初期実装済み

- Fabric 1.20.1向けGradle/LoomプロジェクトとModエントリーポイント
- MTR 4.0.5 Fabric 1.20.1への依存設定
- 車両単位の電動車／付随車、モーター方式、質量、モーター出力、台車数、ブレーキシリンダー圧力を保持する物理設定モデル
- DC直巻／AC VVVFの定トルク域・定出力域を近似する初期牽引モデル
- Siding加速度を上限目標として扱う編成加速度計算
- 牽引力・ブレーキ力・走行抵抗を合算した正味加速度計算（制動力が牽引力に優先）
- ブレーキシリンダー圧力と粘着上限を使う初期制動計算
- 車体左右方向のばね・ダンパー応答モデル
- レール継目、コンプレッサー、制動排気、サスペンション、停止衝撃、フランジ音のイベント強度モデル
- 音響全体／カテゴリ別有効化、音量、距離の設定モデル
- ワールド単位のSiding ID別・車両別設定JSON保存（スキーマバージョン付き、原子的保存、破損ファイル保護）
- サーバー起動時の設定読込／停止時の保存ライフサイクル
- 物理・音響・永続化モデルのJUnitテストとGitHub Actionsビルド
- ActionsからMod JARとJUnitテストレポートを14日間ダウンロード可能

現在の牽引特性曲線とブレーキ較正値は、動作確認用の汎用仮定値であり、特定車両の実測値ではない。現段階の音響実装はイベント強度の算出までで、実際のMinecraftサウンド再生・サウンドインスタンス再利用は未接続。永続化データ層とワールドライフサイクル接続は実装済み。Siding GUIへの組み込み、Siding IDと編成車両の対応付け、クライアント同期、MTR走行処理への接続、Minecraft音声再生は未完了であり、実ゲームでの挙動はまだ保証しない。

## 開発目標

### 1. 車両ごとの走行・制動パラメータ

Sidingの編成／車両設定を拡張し、各車両について次を設定可能にする。

- 電動車／付随車
- モーター方式（直流／交流VVVF）
- 車両質量（kg）
- モーター1基あたりの電気出力
- 台車あたりのモーター数
- 1両あたりの台車数
- 制動時のブレーキシリンダー圧力（kPa）

既存の加速度設定は廃止せず、**加速度目標値**として維持する。実加速度・減速度は、車両質量、モーター特性、モーター数、制動圧力、走行抵抗および粘着制限等から算出する。乗客質量の扱いも設計対象とする。

直流モーターと交流VVVFモーターは速度域に応じた特性曲線を持たせる。実車データが得られる場合はその曲線を優先し、データがない場合の汎用曲線は推定モデルとして明示する。

### 2. 車体の左右振動

台車・車体間のばね／ダンパーを基礎に、曲線通過時の遠心加速度や車体・台車の相対運動に応じて左右振動を計算する。必要に応じてロール、ヨー、蛇行動の近似モデルへ拡張する。

物理状態はサーバー側を基準とし、クライアント側では補間して描画する。見た目の振動によってMTR本来の位置・信号・閉塞判定を破壊しない。

### 3. 動的な走行音

次の音を速度、車両状態、線路形状および物理量に連動させて生成・再生する。

- レール継目通過音
- 主空気だめの圧力回復／コンプレッサー音
- 制動圧力の排気音
- 左右振動に連動するサスペンション音
- 停止時の衝撃音
- 急曲線でのフランジ接触音・きしり音

音声インスタンスの再利用や更新頻度の制御を行い、毎tickの大量生成を避ける。

## 設定UI

Cloth Config等のConfigライブラリを利用する。物理機能・音響機能の有効／無効、音種別の個別無効化、音量、距離、振動表示倍率等を設定可能にする。Configライブラリ側の設定から機能を無効化できるようにする。

車両ごとの物理設定と、クライアント側の表示・音響設定は保存先と同期範囲を分離する。

## 実装上の原則

- 既存MTRの運転操作、速度制限、閉塞、停車処理を維持する。
- 物理計算は単位系を明示し、質量kg、圧力kPa、速度m/s、加速度m/s²を基本とする。UIでkm/h等を使う場合は境界で変換する。
- 制動系では主空気だめ圧力、ブレーキ管圧力、ブレーキシリンダー圧力を混同しない。
- 設定値の範囲検証、旧設定のデフォルト補完、ネットワーク同期、ワールド／編成単位の永続化を実装する。
- サーバーを起動する自動検証は行わない。ビルド、静的検査、ユニットテストを優先する。

## 次の実装順

1. Siding GUIに車両別設定を組み込み、実際のSiding ID・車両順序と保存データを接続する。
2. サーバー権威のネットワーク同期と権限検証を実装する。
3. 実車データまたは調整可能な曲線パラメータによるDC／AC牽引特性の精緻化。
4. ブレーキ管・主空気だめ・ブレーキシリンダーの圧力動特性を実装する。
5. 車体・台車の左右振動を実装する。
6. 動的走行音のMinecraft再生アダプターとConfig画面を実装する。
7. 編成構成、曲線、速度域、制動、音響無効化、負荷時性能を検証する。


## 車両状態 API

`dev.oyama.mtr4physics.physics.VehicleStateApi` はMTRの車両IDを **long** として扱う。JavaScriptの `Number` にIDを変換すると2^53を超える値で整数精度を失うため、JCMスクリプトではIDを取り出さず、`VehicleWrapper` 自体をヘルパーへ渡す。

### JCM Vehicle Scripting

`dev.oyama.mtr4physics.physics.VehicleStateJcmApi` を使用する。JCMの `render(ctx, state, vehicle)` に渡される `vehicle` は `VehicleWrapper` であり、`getId()` はlongを返す。

```javascript
function render(ctx, state, vehicle) {
    // vehicleはJCMのVehicleWrapper。IDをNumber/Stringへ変換しない。
    var trainState = Packages.dev.oyama.mtr4physics.physics.VehicleStateJcmApi.getState(vehicle, 0);
    if (trainState == null) {
        return; // サーバー状態の受信待ち、または未計測
    }

    var voltage = trainState.contactLineVoltageV();
    var current = trainState.motorCurrentA();
    var brakePipe = trainState.brakePipePressureKpa();
    var reservoir = trainState.mainReservoirPressureKpa();
    var cylinder = trainState.brakeCylinderPressureKpa();
}
```

- `VehicleStateJcmApi.getState(vehicleWrapper)`: 先頭車（carIndex 0）の状態を返す。
- `VehicleStateJcmApi.getState(vehicleWrapper, carIndex)`: 指定号車の状態を返す。号車インデックスは0始まり。
- データがまだない場合、範囲外、または引数が不正な場合は `null` を返す。
- 戻り値は `VehicleStateApi.State`。車両IDはlong、サンプル時刻はミリ秒、電圧はV、電流はA、圧力はkPa。力行電流は正、回生電流は負。
- 状態はサーバー権威で計算され、クライアントへ約4Hzで同期される。

### Java API

`VehicleStateApi` の取得メソッドはlong IDを受け取る。

- `getState(long vehicleId, int carIndex)`: 指定号車の電流と編成共通の電圧・圧力をまとめて取得する。
- `getContactLineVoltageV(long vehicleId)`: 架線電圧（V）。
- `getMotorCurrentA(long vehicleId, int carIndex)`: 指定号車のモーター電流（A）。
- `getBrakePipePressureKpa(long vehicleId)`: ブレーキ管圧力（kPa）。
- `getMainReservoirPressureKpa(long vehicleId)`: 主空気だめ圧力（kPa）。
- `getBrakeCylinderPressureKpa(long vehicleId)`: ブレーキシリンダー圧力（kPa）。

各取得メソッドは `Optional` / `OptionalDouble` を返す。車両未登録・未計測・範囲外の号車インデックスでは空値となる。
