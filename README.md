# MTR4-Physics

Minecraft Transit Railway 4（MTR4）向けの車両物理・電力・空気ブレーキ・走行音拡張Modです。

[![Build](https://github.com/nestaida4096/MTR4-Physics/actions/workflows/build.yml/badge.svg?branch=main)](https://github.com/nestaida4096/MTR4-Physics/actions/workflows/build.yml)

## 対応環境

- **Minecraft Java Edition 1.20.1**
- **Fabric**
- **MTR 4.0.5を対象**
- **Java 17以上**
- Modバージョン：`0.1.0`

Forge、NeoForge、他のMinecraftバージョンは対象外です。MTR本体の車両・経路・停車処理にMixinで接続しているため、MTRの異なるバージョンでの動作は保証しません。

## 重要な非対応機能・併用上の制限

**駅の停止位置をMTR標準以外の位置へ変更する他Modの機能は非対応です。使用しないでください。**

例：

- MAGIC MTR AddonのPlatform Stop Position（Start / Middle / Custom）
- 車両長や編成内容に応じて駅構内の任意位置へ停止させるCar Stop Marker
- その他、駅の停止座標・停止目標・停車時の経路位置を変更する機能

MTR4-PhysicsはMTR標準の駅停止位置・停車判定を前提に車両の速度と位置を扱います。これらの機能を併用すると、停止位置の不一致、停車直前・開扉前の後退、停車や開扉の不成立などが発生する可能性があります。該当機能を無効化し、MTR標準の停止位置を使用してください。

停止位置に関係するMTR4-Physics側の補正・互換処理は、今後の検証や別の用途のため**ソースコードに残します**。ただし、コードが残っていることは、上記機能への対応や併用可能性を意味しません。

## 実装済み機能

### 1. 車両別の物理設定

MTRのSiding画面に追加される「車両別物理設定」から、編成内の各号車を個別に設定できます。

- 電動車／付随車
- モーター方式：直流直巻（DC）／交流VVVF（AC）
- 車両質量（kg）
- モーター1基あたりの定格出力（kW）
- 台車あたりのモーター数、1両あたりの台車数
- ブレーキシリンダー圧力（kPa）
- コンプレッサー搭載有無
- 台車・車軸位置、ばね・ダンパー、ブレーキ弁、コンプレッサー等の音響パラメータ

号車選択を切り替えても編集中の値を保持し、保存操作時にサーバーへ送信します。

### 2. 車両運動・ATO

車両ごとの質量・モーター出力・モーター数・制動圧力などから、編成の牽引力と制動力を計算します。

- DC直巻／AC VVVFの速度域に応じた牽引・回生特性
- 編成質量に応じた加速・減速計算
- 勾配による重力成分
- 空気抵抗
- ブレーキ力と粘着上限
- MTRの速度制限・閉塞・停止目標との連携
- 自動運転時の多段ノッチ制御（P1～P7、B1～B7）
- MTR標準の非常ブレーキ経路を維持

通常のATO制御はサービスブレーキを段階的に選択し、非常ブレーキを独自に発令しません。速度制限を超過した場合はB7で制限値まで減速し、速度値を制限値へ直接書き換えません。駅停止要求中は停止目標へ到達するまで制動状態を保持し、B7とNの短周期な往復を抑制します。非常ブレーキはMTR本来の安全処理に委ねます。ATOのノッチ選択や停車・出発時の補助処理は自動運転に限定し、手動運転の操作体系を置き換えません。

### 3. 電力・変電所モデル

ワールド内に変電所ブロックを設置し、右クリックして電源設定を行えます（設定操作には権限が必要です）。

- 直流／交流電源
- 公称電圧（V）
- 交流周波数（Hz）
- 内部電源の有効／無効
- 電気区間ごとの負荷集計
- 電流上限・内部抵抗・回生電力吸収上限・過電圧上限
- 変電所からの距離に応じた架線電圧の連続的な低下
- 編成ごとの電源方式・電圧・周波数の適合判定
- 回生電力を同一区間の力行車両へ共有
- 電圧条件に応じた力行制限・回生失効
- 外部電力Mod向けアダプターAPI

変電所からの距離による電圧係数は、1ブロックを1 mとして次の指数関数で計算します。

`0.8 ^ (距離[m] / 2000)`

これは供給範囲を2,000ブロックで打ち切る設定ではありません。実際に力行できるかどうかは、車両側の電圧適合条件などで判定します。

車両の電源適合プロファイルは、車両別物理設定画面から開ける「車両電源適合設定」で、**電動車のMTR車両定義ID（リソースパックの車両ID）ごとに設定してください**。設定画面は選択中の号車から `VehicleCar.getVehicleId()` を自動取得するため、IDを入力したり、車庫線の物理設定にIDを追加したりする必要はありません。プロファイルは車庫線ごとではなくワールド共通で車両定義IDに紐づきます。出庫・再入庫で変わり得る車両インスタンスIDは、電源プロファイルのキーには使用しません。編成内に異なる電動車の定義IDがある場合、それぞれにプロファイルが必要で、編成全体には許容電圧範囲の共通部分と最も厳しい保護閾値を適用します。プロファイル未設定、または編成内で電源方式・許容電圧範囲が両立しない場合は給電しません。 旧バージョンで車両インスタンスIDをキーに保存したプロファイルは、車両形式を特定できないため自動変換されません。各電動車の定義IDを選択して一度だけ再設定してください。変電所の電圧から車両の定格電圧を自動推定することもありません。設定した許容電圧範囲を外れる低電圧・過電圧では力行できず、回生遮断電圧を超えると回生ブレーキも停止します。例えば1500 V車のプロファイルでは、5 V電源や3000 V架線を適合電源として扱いません。

外部電力Modは `ExternalEnergyAdapterApi` にアダプターを登録して連携します。アダプターは既に取得できる情報から、チャンク読み込みやワールド走査を伴わない供給スナップショットを返す必要があります。

### 4. 空気ブレーキ・回生ブレーキ

空気圧はサーバー側で簡易動特性を計算します。

- ブレーキ管（BP）
- 主空気だめ（MR）
- ブレーキシリンダー（BC）
- コンプレッサーの起動・停止ヒステリシス
- 回生ブレーキと空気ブレーキの協調
- 回生失効時の空気ブレーキへの移行

初期モデルの基準値はBP 500 kPa、MR 850 kPaです。コンプレッサーはMRが基準値の85%以下で起動し、98%以上で停止します。回生使用可能時は制動力の約85%を回生、約15%を空気ブレーキで負担します。回生能力が低下・失効した場合は空気ブレーキ圧を増加させ、約350 msで必要な制動力を引き継ぎます。

これらの値やブレーキ力較正は汎用の初期モデルです。実車の仕様値・実測値を保証するものではありません。

### 5. 走行音・モーター音

車両速度、線路形状、車両ごとの音響パラメータ、ブレーキ・コンプレッサー状態などからイベント強度を計算し、Minecraftのサウンドエンジンで位置付き音声を再生します。

対応する音の種類：

- 車輪・レールの走行音
- レール継目通過音
- 曲線でのフランジ音
- コンプレッサー音
- ブレーキ空気音・排気音
- 台車・車体のサスペンション音
- 停止時の衝撃音

音響モデルは車軸・台車位置を考慮し、連結編成内の発生位置を分けます。音響パラメータは号車ごとに編集できます。

また、MTRのBVE形式モーター音再生に対して、物理モデルから得たモーター出力を音量・ピッチ計算へ渡します。CSVの読み込み、サンプル選択、ループ再生自体はMTR標準処理を使用します。

PCM音声生成器も含み、GitHub Actionsでは `generatePhysicsSounds` タスクによるWAV生成を行います。音響モデルは低次元の近似モデルであり、測定済みの実車音や音圧レベルを再現するものではありません。

### 6. 車両テレメトリHUD・公開API

車両テレメトリHUDには、利用可能な車両について次の情報を表示します。

- 力行可否・電力状態
- 架線電圧（V）
- モーター電流（A）
- ブレーキ管（BP）・主空気だめ（MR）・ブレーキシリンダー（BC）の圧力（kPa）

HUDの表示有無と各表示項目はクライアントごとに管理します。車両状態はサーバーを正とし、近傍クライアントへ同期します。車両状態スナップショットは通常約4 Hzで同期し、電力状態はサーバーtickごとに配信します。

Java向けの読み取りAPIは `dev.oyama.mtr4physics.physics.VehicleStateApi`、JCM Vehicle Scripting向けのブリッジは `VehicleStateJcmApi` です。

#### JCM Vehicle Scripting

`render(ctx, state, vehicle)` の `vehicle`（JCMの `VehicleWrapper`）をそのまま渡します。64 bitの車両IDをJavaScriptの浮動小数点数へ変換しないでください。

```javascript
function render(ctx, state, vehicle) {
    // vehicleはJCMのVehicleWrapper。IDをNumberへ変換しない。
    var trainState =
        Packages.dev.oyama.mtr4physics.physics.VehicleStateJcmApi.getState(vehicle, 0);

    if (trainState == null) {
        return; // サーバー状態の受信前、未計測、範囲外など
    }

    var voltage = trainState.contactLineVoltageV();
    var current = trainState.motorCurrentA();
    var brakePipe = trainState.brakePipePressureKpa();
    var reservoir = trainState.mainReservoirPressureKpa();
    var cylinder = trainState.brakeCylinderPressureKpa();
}
```

- `VehicleStateJcmApi.getState(vehicleWrapper)`：先頭車（carIndex 0）の状態
- `VehicleStateJcmApi.getState(vehicleWrapper, carIndex)`：指定号車の状態。インデックスは0始まり
- データが未到着、未計測、範囲外、または引数が不正な場合は `null` を返します。
- 電流は力行が正、回生が負です。圧力はkPaです。

#### Java API

`VehicleStateApi` はMTR車両IDを `long` として受け取ります。

- `getState(long vehicleId, int carIndex)`：指定号車の電流と編成共通の電圧・圧力
- `getContactLineVoltageV(long vehicleId)`：架線電圧
- `getMotorCurrentA(long vehicleId, int carIndex)`：指定号車のモーター電流
- `getBrakePipePressureKpa(long vehicleId)`：ブレーキ管圧力
- `getMainReservoirPressureKpa(long vehicleId)`：主空気だめ圧力
- `getBrakeCylinderPressureKpa(long vehicleId)`：ブレーキシリンダー圧力

取得結果は `Optional` または `OptionalDouble` です。未登録・未計測・範囲外の場合は空値となります。

## 設定データ

車両別物理設定、変電所、電気区間の関連付け、車両電源適合設定はワールド単位で保存します。

```text
<ワールド保存先>/mtr4physics/physics-settings.json
```

設定JSONにはスキーマバージョンがあり、読込時に旧バージョンの移行と値の検証を行います。保存は一時ファイルを経由した置換方式です。

## ビルド・テスト

必要環境：Java 17、Gradle 8.14。

```bash
gradle test build generatePhysicsSounds --no-daemon
```

GitHub ActionsのBuildワークフローも `main` へのpush時にユニットテスト、Mod JARビルド、PCM音声生成を実行します。成果物にはMod JAR、JUnitレポート、MTR API検査情報、生成WAVが含まれ、14日間保存されます。

自動検証ではMinecraftサーバーを起動しません。ビルド・ユニットテストの成功は、実ゲーム内の全車両・全Mod構成での動作保証を意味しません。

## モデル上の制約

- 牽引曲線・ブレーキ較正・車両諸元の初期値には汎用の仮定値を含みます。実車ごとの測定値に合わせた調整が必要です。
- 空気圧縮機や一部空気系の内部状態は、MTRから直接取得できない値を含むため簡易モデルで推定します。
- 走行音は物理現象を簡略化した音響モデルです。測定済みの車輪・レール応答や車体固有モードを完全に再現するものではありません。
- 外部エネルギーアダプターは、チャンクを強制読み込みせず、利用可能なデータから供給情報を返す必要があります。
- MTR標準以外の駅停止位置を指定する他Mod機能は、上記のとおり非対応です。

## ドキュメント

- [車両力学・ATO・電力モデル](docs/VEHICLE_DYNAMICS_AND_POWER.md)
- [物理音響モデル](docs/SOUND_PHYSICS_MODEL.md)

音声素材は `src/main/resources/assets/mtr4physics/sounds/manual/` に配置し、`sounds.json` からMinecraftのサウンドイベントへ接続しています。

## ライセンス

MIT License
