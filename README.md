<div align="center">

<img src="./assets/app_icon.png" width="96" alt="Nope!-Private Gallery Icon">

# Nope!-Private Gallery

**見せたい写真・動画・書類だけを安全に見せる**<br>
<sub>プライバシー保護ギャラリー＆ドキュメントビューア</sub>

<p>
  <img src="https://img.shields.io/badge/Android-7.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 7.0+">
  <img src="https://img.shields.io/badge/100%25-オフライン-222222?style=flat-square&logo=shield&logoColor=FCCD01" alt="100% オフライン">
  <img src="https://img.shields.io/badge/書類対応-PDF・Office・TXT-FCCD01?style=flat-square&logoColor=222222" alt="PDF・Office・テキスト対応">
  <img src="https://img.shields.io/badge/License-GPL--3.0-blue?style=flat-square" alt="GPL-3.0">
</p>

<img src="./assets/readme_banner.jpg" width="100%" alt="Nope!-Private Gallery Banner">

</div>

---

## 💡 概要

> 「友達や家族にスマホを見せるとき、勝手にスワイプされたら困る…」  
> 「仕事の資料やPDF、表データを渡して見せるとき、他のアプリを見られたくない…」

**選んだ写真・動画・PDF・Office書類・テキストだけを画面に固定表示**し、認証するまで他のファイルやアプリを見られないように守るアプリです。  
見せている間に相手が欲しい項目へチェックを入れておき、返却後に中身や容量を確認しながら一括で共有できます。

---

## 📂 対応ファイル一覧

すべてのファイルを**アプリ内・完全オフライン・閲覧専用**で安全に表示できます。

<table>
  <tr>
    <td align="center" width="50%" valign="top">
      <h3>🖼️</h3>
      <strong>写真・画像</strong><br>
      <sub>JPEG / PNG / WebP<br>HEIC / GIF（アニメ対応）</sub>
    </td>
    <td align="center" width="50%" valign="top">
      <h3>🎬</h3>
      <strong>動画</strong><br>
      <sub>MP4 / WebM / MKV<br>再生・一時停止・シーク対応</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%" valign="top">
      <h3>📕</h3>
      <strong>PDF</strong><br>
      <sub>.pdf<br>縦送り・高速ジャンプ対応</sub>
    </td>
    <td align="center" width="50%" valign="top">
      <h3>📘</h3>
      <strong>Word</strong><br>
      <sub>.docx<br>ページ表示・連続表示対応</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%" valign="top">
      <h3>📗</h3>
      <strong>Excel</strong><br>
      <sub>.xlsx / .xlsm / .xls<br>シート切替タブ・表表示</sub>
    </td>
    <td align="center" width="50%" valign="top">
      <h3>📙</h3>
      <strong>PowerPoint</strong><br>
      <sub>.pptx / .ppsx / .pptm<br>スライド表示・切替対応</sub>
    </td>
  </tr>
  <tr>
    <td align="center" colspan="2" valign="top">
      <h3>📝 テキスト・データファイル</h3>
      <sub><strong>.txt / .log</strong>（メモ・ログ）　•　<strong>.md / .markdown</strong>（見出し等を見やすく整形）<br><strong>.csv / .tsv</strong>（表形式で見やすく表示）</sub>
    </td>
  </tr>
</table>

<sub>※ Wordの旧形式（.doc）やPowerPointの旧形式（.ppt）は非対応です。暗号化されたファイルや極端に大きいファイルは開けない場合があります（テキスト系は大きい場合、先頭部分のみ表示します）。</sub>

---

## 🎯 こんなときにおすすめ

<table>
  <tr>
    <td align="center" width="50%">
      <h3>🧑‍🤝‍🧑</h3>
      <strong>友達・家族に</strong><br>
      <sub>旅行の写真・動画だけを<br>見せたいとき</sub>
    </td>
    <td align="center" width="50%">
      <h3>📱</h3>
      <strong>レジ・受付で</strong><br>
      <sub>QRコードやチケットだけを<br>提示したいとき</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <h3>🧒</h3>
      <strong>お子さんに</strong><br>
      <sub>特定の写真・動画だけを<br>見せたいとき</sub>
    </td>
    <td align="center" width="50%">
      <h3>💼</h3>
      <strong>仕事・資料提示</strong><br>
      <sub>PDF・Word・Excel・スライドを<br>安全に見せたいとき</sub>
    </td>
  </tr>
</table>

---

## 🚀 かんたんな使い方

<p align="center">
  <img src="./assets/readme_flow.jpg" width="100%" alt="4ステップの使い方">
</p>

```mermaid
flowchart TD
    A["🔓 ① アプリを開く<br/>端末ロック解除でそのまま起動"] --> B["📂 ② ファイルを選ぶ<br/>写真・動画・PDF・書類"]
    B --> C["📌 ③ 閲覧スタート<br/>画面を固定して安全に表示"]
    C --> D{"画面固定はON？"}
    D -- "はい" --> E["🛡️ 安心して見せる<br/>ほしい項目に ✓ チェック"]
    D -- "いいえ" --> F["🚨 赤枠で警告<br/>再固定ボタンを表示"]
    F -. "もう一度固定" .-> C
    E --> G["🔒 ④ 解除・画面オフ<br/>トップ画面へ戻る"]
    G --> H["📤 確認・共有<br/>プレビュー・除外・容量確認"]

    style A fill:#FFF8D6,stroke:#FCCD01,stroke-width:2px,color:#222222
    style B fill:#FFF8D6,stroke:#FCCD01,stroke-width:2px,color:#222222
    style C fill:#FCCD01,stroke:#222222,stroke-width:2px,color:#222222
    style D fill:#FFFFFF,stroke:#222222,stroke-width:2px,color:#222222
    style E fill:#E6F7EE,stroke:#2E9E5B,stroke-width:2px,color:#111111
    style F fill:#FFEAEA,stroke:#E53935,stroke-width:2px,color:#8E001C
    style G fill:#F2F2F2,stroke:#444444,stroke-width:2px,color:#222222
    style H fill:#FFF8D6,stroke:#FCCD01,stroke-width:2px,color:#222222
```

### 1️⃣ アプリを開く
- 端末に画面ロックが設定されていれば、**端末のロック解除だけでそのままトップ画面が開きます**（二重のロック解除は不要です）。
- 端末にロックを設定していない場合は、アプリ側のロックで保護します。
- 閲覧モードを終了して戻る際の認証（指紋・顔認証／PIN・パターン）は、端末の「ロック解除延長」がONでも毎回求められます。

### 2️⃣ 見せたいファイルを追加・選択する
- 「＋」ボタンまたは**「書類を追加」**から、写真・動画・PDF・Office書類・テキストを追加できます。
- ギャラリー選択画面では、普段使っているギャラリーアプリや標準フォトピッカーを選べます（**「今回のみ」／「常に使う」**の選択も可能）。
- **複数選択**や**「すべて選択／選択解除」**に対応し、他アプリの**共有メニュー／「他のアプリで開く」**から直接開くこともできます。

### 3️⃣ 「プライベートギャラリーを開始」をタップ
- 選んだファイルだけを全画面で表示し、画面固定モードに入ります。
- **右下のチェックボタン（✓）**で、相手が欲しい項目にその場でチェックを入れられます（チェックした瞬間に自動保存）。

> [!CAUTION]
> **※「アプリは固定されています」の案内で「いいえ」をタップしないようにご注意ください。**  
> 固定されていない状態になると、**画面の外枠が赤く点滅し、警告バナーと「アプリを固定する」ボタン**が表示されます。

### 4️⃣ 元の画面に戻す・確認・共有する
- 左上の「×」ボタンや戻る操作、または**画面オフ・端末ロック画面への移動**で画面固定を解除し、**トップ画面へ戻ります**。
- **共有から開いた閲覧画面**も、固定解除時は本アプリのトップ画面へ戻ります。
- **返却後の確認・共有シート**では、次の操作ができます。
  - **個別プレビュー**：ファイルを拡大確認できます（確認中は**黄色い点滅枠と上部の注意帯**で、そのまま相手へ渡さないようお知らせします）。
  - **履歴を壊さない除外切替**：チェックを外した項目は**暗く「除外」表示**になり、共有・送信時だけ外せます。
  - **容量の見える化**：各サムネイル左上に**個別容量**、ヘッダーに**選択中の合計容量**（除外がある場合は全体容量も併記）をリアルタイム表示します。
- 後から見返したいときは、トップ画面上部の**「保存したチェック一覧」カード**（合計容量つき）からいつでも開けます。

> [!TIP]
> **困ったときは電源ボタンで安心解除**  
> 解除操作に迷ったときは、**電源ボタンで画面を消す**または**ロック画面へ移る**だけで画面固定が自動解除され、チェックも保存されたままトップ画面へ戻れる状態になります。  
> ※端末側の設定や表示タイミングによっては、OSの固定確認ダイアログが残る場合があります。認証なしで固定が外れた場合は、警告を維持してトップ画面が見えないよう保護します。

---

## 📖 見やすさ・操作性のこだわり

<table>
  <tr>
    <td width="50%" valign="top">
      <strong>📑 単ページ／連続の切替</strong><br>
      <sub>PDF・Word・PowerPointなどで切替可能。単ページ表示は縦・横・折りたたみ画面に合わせて自動でぴったり収まります。</sub>
    </td>
    <td width="50%" valign="top">
      <strong>⚡ 長い資料もすぐ移動</strong><br>
      <sub>PDFは縦スワイプ送りや右端の高速スクロールに対応。<code>P.x / N</code> をタップするとスライダー・番号指定で一発移動できます。</sub>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <strong>📊 Excelシート切替タブ</strong><br>
      <sub>複数シートのあるExcelも、下部のタブをタップするだけでスムーズに切り替えられます。</sub>
    </td>
    <td width="50%" valign="top">
      <strong>🔤 文字サイズ調整＆誤操作防止</strong><br>
      <sub>テキストはボタンで文字の大小を変更可能。書類はすべて閲覧専用で、文字コピーやリンクの誤起動を防ぎます。</sub>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <strong>🗂️ 全ファイル共通の切替バー</strong><br>
      <sub>写真・動画・PDF・書類が混在していても、下部のバーにファイル名・アイコン・チェック状態が並びワンタップで切替できます。</sub>
    </td>
    <td width="50%" valign="top">
      <strong>👆 余白タップですっきり表示</strong><br>
      <sub>余白タップでファイル名やボタンを隠して細部を確認可能。動画の再生・シークバーも重ならない位置に配置しています。</sub>
    </td>
  </tr>
  <tr>
    <td colspan="2" valign="top">
      <strong>🔒 誤スワイプ対策（切替ロック）</strong><br>
      <sub>複数ページの資料閲覧時は縦操作中の横スワイプを抑止し、右上の<strong>「切替ロック」</strong>（初期値：OFF）で別ファイルへの誤移動も防げます。</sub>
    </td>
  </tr>
</table>

---

## ⚙️ 主な設定メニュー（右上の ⋮ ）

| 項目・初期値 | 内容 |
| :--- | :--- |
| **履歴を残す**<br>`初期値: ON` | OFFにすると未チェックのファイルを整理し、チェック済みは**「保存したチェック一覧」内だけに保持してトップ画面には残しません**（ON時はチェックなしと同じ扱い）。 |
| **パターン/PINで認証**<br>`初期値: OFF` | 生体認証を使わず、パターン・PIN・パスワードのみで認証します。 |
| **共有時認証スキップ**<br>`初期値: OFF` | 共有から開いたときすぐ閲覧画面を表示します（戻るときは認証が必要）。 |
| **表示中は通知をミュート**<br>`初期値: OFF` | 閲覧中だけ通知をミュートし、終了時に自動で元に戻します。 |
| **ロック画面の通知設定** | 端末の「ロック画面の通知」を非表示・内容非表示にする案内と設定ショートカットを開きます。 |
| **画像選択アプリを変更** | 「常に使う」に設定したギャラリーアプリをいつでも変更・解除できます。 |
| **書類を追加** | PDF・Word・Excel・PowerPoint・テキストなどをまとめて追加できます。 |
| **保存したチェック一覧** | 保存済み履歴を**件数・合計容量つき**で確認・除外調整・共有できます。履歴を削除しても**トップ画面で選択・表示中のファイルは消えません**。 |
| **選択項目を共有／削除** | 選択中のファイルを一括共有または削除します（**削除・クリア時は確認ダイアログを表示**）。 |

---

## 🛡️ プライバシーと安心ポイント

<p align="center">
  <img src="./assets/readme_privacy.jpg" width="100%" alt="プライバシー保護と安心設計">
</p>

本アプリはプライバシーを最優先にし、**インターネット通信なしで動作する完全オフライン設計**です。

<table>
  <tr>
    <td width="50%" valign="top">
      <strong>🚫 外部送信ゼロ</strong><br>
      <sub>写真・動画・書類が端末の外へ送られることは一切ありません。</sub>
    </td>
    <td width="50%" valign="top">
      <strong>✅ 選んだファイルだけ使用</strong><br>
      <sub>あなたが明示的に追加・共有したファイル以外は参照しません。</sub>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <strong>🔐 録画・スクショ防止</strong><br>
      <sub>閲覧中の画面録画や履歴サムネイルからの覗き見を防ぎます。</sub>
    </td>
    <td width="50%" valign="top">
      <strong>🔕 自動通知ミュート</strong><br>
      <sub>任意設定で閲覧中のみ通知を抑制。通知の中身を読むことはありません。</sub>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <strong>☁️ バックアップ除外</strong><br>
      <sub>アプリ内のファイルはクラウド保存・端末間転送の対象から外れます。</sub>
    </td>
    <td width="50%" valign="top">
      <strong>🗑️ 誤削除・誤操作防止</strong><br>
      <sub>削除やクリア時は確認ダイアログを表示。履歴削除で選択中ファイルが消えることもありません。</sub>
    </td>
  </tr>
  <tr>
    <td colspan="2" valign="top">
      <strong>🔔 ロック画面の通知警告</strong><br>
      <sub>端末設定でロック画面に通知内容が見える状態のとき、注意喚起と設定画面への案内を表示します（アプリが端末設定を勝手に変更することはありません）。</sub>
    </td>
  </tr>
</table>

<sub>※ カメラ・マイク・位置情報・連絡先・電話などの個人情報は一切使用しません。</sub>

---

## 📱 折りたたみ・大画面端末への対応

- **画面サイズに自動最適化** — 折りたたみスマホのカバー画面／メイン画面、縦向き／横向きのどの状態でも写真や書類を見やすく表示します。
- **Galaxy端末（One UI）で動作確認済み** — ギャラリー連携や画面固定・ロック連動に対応しています。

| 項目 | 動作確認環境 |
| :--- | :--- |
| **端末** | Galaxy Z Fold7 |
| **OS** | One UI 9 |

---

## 📄 ライセンス

本アプリは **GNU General Public License v3.0 (GPL-3.0)** の下で公開されています。  
詳細は [LICENSE](LICENSE) ファイルをご確認ください。

<sub>※ 記載されている会社名・製品名（Android、Google フォト、Samsung、Galaxy、One UI、Word、Excel、PowerPoint 等）は各社の商標または登録商標です。本アプリは各社の公式アプリではありません。</sub>
