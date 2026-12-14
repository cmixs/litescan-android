# 輕掃 LiteScan

![輕掃，離線掃描 QR Code 與條碼](store/feature.png)

輕量 Android 離線掃碼器。支援相機、相簿與快捷面板，無廣告、不保存掃描紀錄。

**1.4.1** · Android 8.0+ · 目標 API 36 · [隱私權政策](PRIVACY.md)
[下載已簽署的 APK（約 69 KiB）](https://github.com/cmixs/litescan-android/raw/refs/heads/main/dist/LiteScan-1.4.1.apk) · [SHA-256 校驗碼](dist/SHA256SUMS)


支援 QR Code、Data Matrix、EAN-13、EAN-8、UPC-A、UPC-E、Code 39、Code 128 與 ITF。可從右上角「＋ 快捷面板」加入圖塊。Android 12 以下可在系統快捷面板的編輯模式加入。點選 ⓘ 即可離線查看隱私權政策。

Android 8.0 以上，直向使用。點取景畫面可重新對焦，閒置一分鐘暫停相機。可從系統選擇器匯入圖片。辨識在本機執行，網址需手動點選才會交給其他應用程式。複製的內容會進入系統剪貼簿。

介面使用原生 View 和向量圖示。相機採用 Android Camera 相容 API，搭配單一 NV21 回呼緩衝區及背景解碼執行緒。實機預覽與對焦表現仍需測試。

## 建置

在 Linux 使用 Java 21、zip、unzip、Android SDK Build Tools 35.0.0。將 SDK 環境變數指向放有以下檔案的資料夾。

- android.jar 取自 Android SDK Platform 36
- [ecj.jar](https://repo.maven.apache.org/maven2/org/eclipse/jdt/ecj/3.38.0/ecj-3.38.0.jar)
- [zxing.jar](https://repo.maven.apache.org/maven2/com/google/zxing/core/3.5.3/core-3.5.3.jar)

- [bundletool.jar](https://github.com/google/bundletool/releases/download/1.18.2/bundletool-all-1.18.2.jar) 僅建置 AAB 需要

將 BT 指向 Build Tools 目錄。測試使用合成的 RGB 圖片及旋轉、反色的亮度資料。

```bash
bash test.sh
bash positions.sh
export KEY="$PWD/my-release.p12"
keytool -genkeypair -keystore "$KEY" -keyalg RSA -keysize 3072 -validity 10000 -alias scan -dname CN=LiteScan
read -rs PASS
export PASS
BUNDLE=1 bash build.sh  # 只需要 APK 時可省略 BUNDLE=1
unset PASS
```

請妥善保存自己的簽署金鑰。原始碼不含已發行 APK 的私鑰。以其他金鑰簽署的版本需先移除舊版才能安裝。

## 1.0.1 修正

保留 ZXing 列舉的 values() 與 valueOf()，修正 R8 最佳化後建立 EnumMap 時發生的初始化錯誤。建置會自動檢查 APK 內的列舉方法。也可用 bash test/check-release.sh LiteScan.apk 獨立檢查。

## 1.1.0 快捷面板

Android 13 以上可在主畫面點「＋ 快捷面板」並確認新增。也可以下拉展開快捷面板，在編輯模式把「輕掃」拖到常用區。Android 8 至 12 請使用手動方式。

按圖塊會開啟掃碼畫面。手機鎖定時須先解鎖。圖塊服務本身不開啟相機。

實機驗收項目包含首次加入、取消、重複加入、手動移除再加入，以及從鎖定畫面、結果頁及閒置暫停狀態點擊圖塊。

## 1.1.1 快捷面板圖示

縮小掃描框並調細筆畫，保留桌面圖示及原有操作。

## 1.2.0 輕量化

直接使用支援的 ZXing 解碼器，透過 zipalign -z 壓縮，保留 Android 8 以上使用的 APK v2、v3 簽章。相機回呼資料在交還前就地裁切及旋轉，相簿以逐列方式轉換灰階。以 1280×720 預覽為例，省去 518,400 bytes 的裁切陣列。這是陣列大小的計算值，實際用量依裝置而異。

## 1.3.0 相機解碼優化

直接依顯示方向尋址，略過整張影格的搬移與旋轉。沿用 ZXing 3.5.3 的二值化規則，在 NV21 色度區暫存區塊統計值，略過可確定全白的區塊。顯示結果時解除取景畫面參照。解析度選擇、140 ms 間隔、反色週期及辨識格式維持不變。

用 OpenJDK 21 執行 bash bench.sh，或將舊版 Decoder.java 路徑作為第一個參數。每組 1280×720 合成畫面先暖機 3 輪，接著測 7 輪，每輪 60 張。下表列出每張影格的解碼執行緒配置量與 CPU 時間，時間採各輪平均值的中位數，含複製測試輸入。這些數據無法代表 Android 整機記憶體、電量或實際拍攝成功率。

|情境|1.2.0 bytes|1.3.0 bytes|1.2.0 µs|1.3.0 µs|
|---|---:|---:|---:|---:|
|低對比無碼|101840|67632|1321|825|
|QR|113016|78808|2119|1146|
|Code 128|22873|17225|922|303|
|雜訊|163774|129566|6981|6838|

## 1.4.0 一維條碼辨識

保留中央優先和原本的水平取樣位置。沒有足夠黑色條紋時，改查垂直方向或靠近取景框邊緣的條碼。每幀仍最多送 15 列進行一維解碼，部分畫面會多讀取候選列。在相機緩衝區的色度部分暫存上一筆候選列，避免重複嘗試相同內容。反轉條碼時直接使用現有位元陣列。QR Code 和 Data Matrix 沿用原先的二值化規則，改用滑動加總減少運算。

執行 bash test.sh 檢查位元反轉、像素、無碼畫面與各種格式，bash positions.sh 檢查七種一維條碼、四種角度與五種偏移組合。用 bash positions.sh /path/to/old/Decoder.java 可比較舊版。140 組合成位置測試專門檢驗取樣範圍，不能推估實際辨識率、耗電或記憶體峰值。

OpenJDK 21 三次執行 bench.sh 的中位數。CPU 單位為每幀微秒，配置量為每幀 bytes。相機解析度、掃描間隔與反色週期不變，實機資源使用未量測。

|情境|1.3 CPU|1.4 CPU|1.3 配置量|1.4 配置量|
|---|---:|---:|---:|---:|
|低對比無碼|739|695|67632|67632|
|QR|1135|897|78808|69458|
|Code 128|301|241|17225|13313|
|隨機雜訊|6635|6812|129566|127886|
