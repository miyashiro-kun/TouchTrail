package com.ian.touchtrail

import android.content.Context

/** Terjemahan ringan. Teks bahasa Indonesia jadi kuncinya. 0=id, 1=en, 2=ja, 3=Jawa Pekalongan-Batang. */
object L {
    val names = arrayOf("Indonesia", "English", "日本語", "Jawa (Pekalongan-Batang)")
    var lang = 0
        private set
    private fun sp(c: Context) = c.getSharedPreferences("lang", Context.MODE_PRIVATE)
    fun init(c: Context) { lang = sp(c).getInt("lang", 0) }
    fun set(c: Context, i: Int) { lang = i; sp(c).edit().putInt("lang", i).apply() }

    fun t(id: String): String = if (lang == 0) id else map[id]?.get(lang - 1) ?: id

    /** Status dari service disimpan dalam bahasa Indonesia; diterjemahkan saat ditampilkan. */
    fun status(s: String): String = if (lang == 0) s else states.fold(s) { r, x -> r.replace(x[0], x[lang]) }

    private val states = listOf(
        arrayOf("Aktif: membaca", "Active: reading", "動作中: 読み取り", "Urip: moco"),
        arrayOf("Memulai...", "Starting...", "起動中...", "Lagi miwiti..."),
        arrayOf("Mati", "Off", "オフ", "Mati"),
        arrayOf("Izin \"Tampil di atas aplikasi lain\" belum diberikan", "Overlay permission not granted", "重ねて表示が未許可です", "Izin overlay durung diwenehi"),
        arrayOf("Gagal membuat overlay:", "Couldn't create overlay:", "オーバーレイ作成に失敗:", "Gagal gawe overlay:"),
        arrayOf("Layar sentuh tidak terbaca.", "Touchscreen not readable.", "タッチ画面を読めません。", "Layar tutul ra kewoco."),
        arrayOf("Tidak bisa menjalankan getevent.", "Can't run getevent.", "geteventを実行できません。", "Ra iso nglakoke getevent."),
        arrayOf("Terputus:", "Disconnected:", "切断:", "Pedhot:"),
        arrayOf("Mencoba lagi...", "Retrying...", "再試行中...", "Dijajal maneh..."),
    )
    private val map = mapOf(
        "Pairing ditolak" to arrayOf("Pairing rejected", "ペア設定が拒否されました", "Pairing ditolak"),
        "Gagal, coba lagi dengan kode baru." to arrayOf("Failed, try again with a new code.", "失敗。新しいコードで再試行してください。", "Gagal, jajal maneh nganggo kode anyar."),
        "Ganti show tap mu" to arrayOf("Change your show taps", "タップ表示を変えよう", "Ganti show tap-mu po'o"),
        "Status trail" to arrayOf("Trail status", "軌跡の状態", "Kahanan trail"),
        "Gambar gagal dibuka" to arrayOf("Couldn't open the image", "画像を開けませんでした", "Gambare ra iso dibukak"),
        "Trail" to arrayOf("Trail", "軌跡", "Trail"),
        "Pengaturan" to arrayOf("Settings", "設定", "Setelan"),
        "Terapkan" to arrayOf("Apply", "適用", "Pasang"),
        "Diterapkan ✓" to arrayOf("Applied ✓", "適用済み ✓", "Wis kepasang ✓"),
        "Versi" to arrayOf("Version", "バージョン", "Versi"),
        "Jejak sentuh" to arrayOf("Touch trail", "タッチの軌跡", "Tilas tutulan"),
        "Sembunyikan Show taps bawaan" to arrayOf("Hide built-in Show taps", "標準のタップ表示を隠す", "Delikke Show taps asline"),
        "Pulihkan Show taps saat mati" to arrayOf("Restore Show taps when off", "オフ時にタップ表示を戻す", "Balekke Show taps nek dipateni"),
        "Suara \"ehe\" (Paimon)" to arrayOf("\"ehe\" sound (Paimon)", "「えへ」の音 (Paimon)", "Swara \"ehe\" (Paimon)"),
        "Lainnya" to arrayOf("More", "その他", "Liyane"),
        "Bahasa" to arrayOf("Language", "言語", "Basa"),
        "Hubungkan ADB" to arrayOf("Connect ADB", "ADBに接続", "Sambungke ADB"),
        "Opsi Developer" to arrayOf("Developer options", "開発者向けオプション", "Opsi Developer"),
        "Opsi Developer belum aktif" to arrayOf("Developer options are off", "開発者向けオプションが無効です", "Opsi Developer durung urip"),
        "Tes root" to arrayOf("Test root", "rootを確認", "Jajal root"),
        "Root tersedia" to arrayOf("Root available", "rootが使えます", "Root-e ono"),
        "Root tidak tersedia" to arrayOf("Root not available", "rootは使えません", "Root-e ra ono"),
        "Cek update" to arrayOf("Check for updates", "アップデートを確認", "Cek update"),
        "Tentang" to arrayOf("About", "このアプリについて", "Babagan"),
        "Kredit library" to arrayOf("Library credits", "ライブラリ", "Kredit library"),
        "Tutup" to arrayOf("Close", "閉じる", "Tutup"),
        "Gambar kartu" to arrayOf("Card image", "カード画像", "Gambar kertu"),
        "Pilih gambar lain" to arrayOf("Choose another image", "別の画像を選ぶ", "Pilih gambar liyane"),
        "Hapus gambar" to arrayOf("Remove image", "画像を削除", "Busak gambare"),
        "Gambar" to arrayOf("Image", "画像", "Gambar"),
        "Ukuran" to arrayOf("Size", "サイズ", "Ukuran"),
        "Aura kartu" to arrayOf("Card aura", "カードのオーラ", "Aura kertu"),
        "Hue" to arrayOf("Hue", "色相", "Warna"),
        "Panjang" to arrayOf("Length", "長さ", "Dawane"),
        "Pudar" to arrayOf("Fade", "フェード", "Ilange"),
        "Status" to arrayOf("Status", "状態", "Kahanan"),
        "Trail mati. Pilih kartu lalu tekan Terapkan." to arrayOf("Trail is off. Pick a card, then tap Apply.", "軌跡はオフです。カードを選んで適用を押してください。", "Trail-e mati. Pilih kertu terus pencet Pasang."),
        "Matikan trail" to arrayOf("Turn off trail", "軌跡をオフ", "Pateni trail"),
        "Beri izin overlay" to arrayOf("Allow overlay", "重ねて表示を許可", "Izinke overlay"),
        "Beri izin Shizuku" to arrayOf("Allow Shizuku", "Shizukuを許可", "Izinke Shizuku"),
        "Buka Shizuku" to arrayOf("Open Shizuku", "Shizukuを開く", "Bukak Shizuku"),
        "Unduh Shizuku" to arrayOf("Get Shizuku", "Shizukuを入手", "Undhuh Shizuku"),
        "Beri izin tampil di atas aplikasi lain dulu" to arrayOf("Allow display over other apps first", "先に他のアプリの上への表示を許可してください", "Izinke tampil neng nduwur aplikasi liyo dhisik"),
        "Butuh Android 11 ke atas" to arrayOf("Requires Android 11 or newer", "Android 11以降が必要です", "Kudu Android 11 munggah"),
        "Izinkan notifikasi Touch Trail dulu" to arrayOf("Allow Touch Trail notifications first", "先に通知を許可してください", "Izinke notifikasine dhisik"),
        "Nyalakan Wireless debugging, lalu pilih Pair with pairing code" to arrayOf("Turn on Wireless debugging, then Pair with pairing code", "ワイヤレスデバッグをオンにしてペア設定コードを選択", "Uripke Wireless debugging, terus pilih Pair with pairing code"),
        "Aktifkan Opsi Developer dulu" to arrayOf("Enable developer options first", "先に開発者向けオプションを有効にしてください", "Uripke Opsi Developer dhisik"),
        "Cek update hanya aktif di APK dari GitHub Actions" to arrayOf("Updates only work in GitHub Actions APKs", "GitHub ActionsのAPKのみ対応です", "Cek update mung iso neng APK seko GitHub Actions"),
        "Memeriksa…" to arrayOf("Checking…", "確認中…", "Lagi dicek…"),
        "Sudah versi terbaru" to arrayOf("You're up to date", "最新版です", "Wis versi paling anyar"),
        "Unduh" to arrayOf("Download", "ダウンロード", "Undhuh"),
        "Nanti" to arrayOf("Later", "後で", "Mengko be"),
        "Gagal memeriksa update" to arrayOf("Update check failed", "アップデートを確認できません", "Gagal ngecek update"),
        "Pairing ADB" to arrayOf("ADB pairing", "ADBペア設定", "Pairing ADB"),
        "Menghubungkan…" to arrayOf("Connecting…", "接続中…", "Lagi nyambung…"),
        "Buka Wireless debugging > Pair with pairing code" to arrayOf("Open Wireless debugging > Pair with pairing code", "ワイヤレスデバッグ > ペア設定コードを開く", "Bukak Wireless debugging > Pair with pairing code"),
        "Masukkan kode" to arrayOf("Enter code", "コードを入力", "Lebokke kode"),
        "Kode 6 digit" to arrayOf("6-digit code", "6桁のコード", "Kode 6 angka"),
        "Port ditemukan. Masukkan kode 6 digit." to arrayOf("Port found. Enter the 6-digit code.", "ポートを検出。6桁のコードを入力。", "Port-e ketemu. Lebokke kode 6 angka."),
        "Port belum terdeteksi atau kode salah. Ketik: kode, atau port spasi kode." to arrayOf("Port not found or wrong code. Type: code, or port space code.", "ポート未検出かコードが違います。「コード」か「ポート コード」を入力。", "Port-e durung ketemu utowo kodene salah. Ketik: kode, utowo port spasi kode."),
        "Berhasil. Kembali ke Touch Trail lalu tekan Terapkan." to arrayOf("Done. Return to Touch Trail and tap Apply.", "成功。アプリに戻って適用を押してください。", "Wis iso. Balik neng Touch Trail terus pencet Pasang."),
        "Touch Trail aktif" to arrayOf("Touch Trail is on", "Touch Trail 実行中", "Touch Trail urip"),
        "Jejak sentuhan menggantikan lingkaran Show taps" to arrayOf("Touch trails replace the Show taps circle", "軌跡がタップ表示の代わりになります", "Tilas tutulan ngganteni bunderan Show taps"),
        "Pengganti Show taps dengan jejak sentuhan. Jejak berasal dari Geez Launcher.\nLisensi GPL-3.0." to arrayOf("Replaces Show taps with touch trails. Trails come from Geez Launcher.\nGPL-3.0 license.", "タップ表示を軌跡に置き換えます。軌跡はGeez Launcher由来です。\nGPL-3.0ライセンス。", "Ngganti Show taps nganggo tilas tutulan. Trail-e seko Geez Launcher.\nLisensi GPL-3.0."),
    )
}
