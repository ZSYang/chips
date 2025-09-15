class MainActivity : AppCompatActivity() {

    private lateinit var httpServer: MyHttpServer
    private var serverPort = 8080

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // 启动本地服务器
        try {
            httpServer = MyHttpServer(this, serverPort)
            httpServer.start()
            Toast.makeText(this, "服务器启动在端口 $serverPort", Toast.LENGTH_SHORT).show()
        } catch (e: IOException) {
            Toast.makeText(this, "服务器启动失败: ${e.message}", Toast.LENGTH_LONG).show()
            e.printStackTrace()
        }

        // 生成二维码按钮
        findViewById<Button>(R.id.btnGenerateQR).setOnClickListener {
            val ipAddress = NetworkUtil.getLocalIpAddress(this)
            if (ipAddress == null) {
                Toast.makeText(this, "无法获取本机IP，请连接Wi-Fi", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val url = "http://$ipAddress:$serverPort"
            val qrBitmap = QRCodeUtil.generate(url)
            if (qrBitmap != null) {
                AlertDialog.Builder(this)
                    .setTitle("扫描加入房间")
                    .setPositiveButton("关闭") { _, _ -> }
                    .setView(ImageView(this).apply { setImageBitmap(qrBitmap) })
                    .show()
            }
        }

        // 显示 WebView（App 自身也显示）
        val webView = findViewById<WebView>(R.id.webView)
        webView.settings.javaScriptEnabled = true
        val localIp = NetworkUtil.getLocalIpAddress(this) ?: "localhost"
        webView.loadUrl("http://$localIp:$serverPort")
    }

    override fun onDestroy() {
        super.onDestroy()
        httpServer.stop()
    }
}