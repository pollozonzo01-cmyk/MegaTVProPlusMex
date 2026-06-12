package com.megasoccerpluspro

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.webkit.*
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ProgressBar
import java.io.ByteArrayInputStream

class MainActivity : Activity() {

    private lateinit var webView: WebView
    private lateinit var progressBar: ProgressBar
    private lateinit var container: FrameLayout
    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var originalSystemUiVisibility = 0

    // Referencias a los botones de las 6 pestañas
    private lateinit var btnParrillaTv: Button
    private lateinit var btnPelotaLibre: Button
    private lateinit var btnFutbolLibres: Button
    private lateinit var btnCanalesMexico: Button
    private lateinit var btnCxtvLive: Button
    private lateinit var btnPhotocallTv: Button

    companion object {
        // URLs de las seis pestañas principales de la app (Hub de Deportes y TV Definitivo)
        const val PARRILLA_TV_URL = "https://www.parrilla-tv.online/"
        const val PELOTA_LIBRE_URL = "https://pelotaalibre.su/home.php"
        const val FUTBOL_LIBRES_URL = "https://futbol-libres.su/"
        const val CANALES_MEXICO_URL = "https://www.canalesdemexicoenvivo.com/"
        const val CX_TV_URL = "https://www.cxtvlive.com/tv/country/mexico"
        const val PHOTOCALL_TV_URL = "https://photocall.tv/"

        // User-agent de Chrome desktop — mejor compatibilidad con players de streaming
        const val USER_AGENT = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Pantalla siempre encendida + fullscreen
        window.addFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
            WindowManager.LayoutParams.FLAG_FULLSCREEN
        )
        setImmersiveMode()
        setContentView(R.layout.activity_main)

        container    = findViewById(R.id.container)
        progressBar  = findViewById(R.id.progressBar)
        webView      = findViewById(R.id.webView)

        // Enlazar los botones de pestañas
        btnParrillaTv = findViewById(R.id.btn_parrilla_tv)
        btnPelotaLibre = findViewById(R.id.btn_pelota_libre)
        btnFutbolLibres = findViewById(R.id.btn_futbol_libres)
        btnCanalesMexico = findViewById(R.id.btn_canales_mexico)
        btnCxtvLive = findViewById(R.id.btn_cxtv_live)
        btnPhotocallTv = findViewById(R.id.btn_photocall_tv)

        setupWebView()
        setupTabs()
        clearPrivateData()
        
        // Cargar por defecto la primera pestaña (Parrilla TV - Canales Premium MEX/ESP)
        btnParrillaTv.isSelected = true
        webView.loadUrl(PARRILLA_TV_URL)
    }

    private fun setupTabs() {
        // Función auxiliar para deseleccionar todos los botones y marcar el activo
        fun selectTab(selectedButton: Button, url: String) {
            btnParrillaTv.isSelected = false
            btnPelotaLibre.isSelected = false
            btnFutbolLibres.isSelected = false
            btnCanalesMexico.isSelected = false
            btnCxtvLive.isSelected = false
            btnPhotocallTv.isSelected = false

            selectedButton.isSelected = true
            webView.loadUrl(url)
        }

        btnParrillaTv.setOnClickListener {
            selectTab(btnParrillaTv, PARRILLA_TV_URL)
        }

        btnPelotaLibre.setOnClickListener {
            selectTab(btnPelotaLibre, PELOTA_LIBRE_URL)
        }

        btnFutbolLibres.setOnClickListener {
            selectTab(btnFutbolLibres, FUTBOL_LIBRES_URL)
        }

        btnCanalesMexico.setOnClickListener {
            selectTab(btnCanalesMexico, CANALES_MEXICO_URL)
        }

        btnCxtvLive.setOnClickListener {
            selectTab(btnCxtvLive, CX_TV_URL)
        }

        btnPhotocallTv.setOnClickListener {
            selectTab(btnPhotocallTv, PHOTOCALL_TV_URL)
        }
    }

    @SuppressLint("SetJavaScriptEnabled", "RequiresFeature")
    private fun setupWebView() {
        val settings = webView.settings

        // ── JavaScript y medios ──────────────────────────────────────────────
        settings.javaScriptEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        settings.allowFileAccess = true
        settings.allowContentAccess = true

        // ── Rendimiento / hardware ───────────────────────────────────────────
        @Suppress("DEPRECATION")
        settings.setRenderPriority(WebSettings.RenderPriority.HIGH)
        settings.cacheMode = WebSettings.LOAD_NO_CACHE
        webView.setLayerType(View.LAYER_TYPE_HARDWARE, null)

        // ── Layout ───────────────────────────────────────────────────────────
        settings.useWideViewPort     = true
        settings.loadWithOverviewMode = true
        settings.domStorageEnabled   = true
        settings.databaseEnabled     = true
        settings.setSupportZoom(false)
        settings.builtInZoomControls  = false
        settings.displayZoomControls  = false

        // ── User-Agent desktop Chrome ────────────────────────────────────────
        settings.userAgentString = USER_AGENT

        // ── Mixed content (HTTP dentro de HTTPS — necesario para streams) ────
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW

        // ── Anti-popup: bloquear ventanas emergentes del sitio ───────────────
        settings.javaScriptCanOpenWindowsAutomatically = false
        settings.setSupportMultipleWindows(false)

        webView.scrollBarStyle       = View.SCROLLBARS_INSIDE_OVERLAY
        webView.isScrollbarFadingEnabled = true

        // ════════════════════════════════════════════════════════════════════
        //  WebViewClient — aquí vive el bloqueo de anuncios tipo Brave
        // ════════════════════════════════════════════════════════════════════
        webView.webViewClient = object : WebViewClient() {

            private var lastLaunchTime = 0L

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                progressBar.visibility = View.VISIBLE
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                progressBar.visibility = View.GONE
                injectAdBlockCSS(view)
                optimizeForTV(view)
            }

            /**
             * NÚCLEO DEL BLOQUEADOR — intercepta CADA petición de red.
             * Si detecta un stream .m3u8 o .mpd, lo abre en el reproductor nativo.
             * Si AdBlocker.shouldBlock() devuelve non-null → petición de anuncio cancelada.
             * Si devuelve null → petición pasa normal.
             */
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val url = request?.url?.toString()
                
                // Interceptar .m3u8 y .mpd, omitiendo los segmentos parciales .ts o llaves .key
                if (url != null && (url.contains(".m3u8") || url.contains(".mpd")) && 
                    !url.contains("/ts") && !url.contains(".ts") && !url.contains(".key")) {
                    
                    val currentTime = System.currentTimeMillis()
                    if (currentTime - lastLaunchTime > 3000) { // Evita lanzamientos duplicados (cooldown de 3s)
                        lastLaunchTime = currentTime
                        
                        val headers = request.requestHeaders ?: emptyMap()
                        val referer = headers["Referer"] ?: headers["referer"] ?: view?.url ?: ""
                        val userAgent = headers["User-Agent"] ?: headers["user-agent"] ?: USER_AGENT
                        
                        view?.post {
                            val context = view.context
                            val intent = Intent(context, PlayerActivity::class.java).apply {
                                putExtra(PlayerActivity.EXTRA_STREAM_URL, url)
                                putExtra(PlayerActivity.EXTRA_REFERER, referer)
                                putExtra(PlayerActivity.EXTRA_USER_AGENT, userAgent)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                        }
                    }
                    
                    // Retornar una respuesta vacía para detener la carga dentro del WebView
                    return WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
                }

                // Intentar bloquear anuncios
                AdBlocker.shouldBlock(url)?.let { return it }
                
                return super.shouldInterceptRequest(view, request)
            }

            // Fallback para Android < 5.0 (API 21) — TV Box muy antiguas
            @Suppress("DEPRECATION", "OverridingDeprecatedMember")
            override fun shouldInterceptRequest(
                view: WebView?,
                url: String?
            ): WebResourceResponse? {
                AdBlocker.shouldBlock(url)?.let { return it }
                return super.shouldInterceptRequest(view, url)
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val url = request?.url?.toString() ?: return false
                // Bloquear redirecciones a dominios de anuncios
                AdBlocker.shouldBlock(url)?.let { return true }
                return false
            }

            // Fallback para Android < 5.0
            @Suppress("DEPRECATION", "OverridingDeprecatedMember")
            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                AdBlocker.shouldBlock(url)?.let { return true }
                return false
            }
        }

        // ════════════════════════════════════════════════════════════════════
        //  WebChromeClient — fullscreen de video + permisos
        // ════════════════════════════════════════════════════════════════════
        webView.webChromeClient = object : WebChromeClient() {

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (customView != null) { onHideCustomView(); return }
                customView         = view
                customViewCallback = callback
                originalSystemUiVisibility = window.decorView.systemUiVisibility
                container.addView(
                    customView, FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    )
                )
                webView.visibility = View.GONE
                setImmersiveMode()
            }

            override fun onHideCustomView() {
                customView?.let { container.removeView(it) }
                customView = null
                webView.visibility = View.VISIBLE
                customViewCallback?.onCustomViewHidden()
                customViewCallback = null
                window.decorView.systemUiVisibility = originalSystemUiVisibility
                setImmersiveMode()
            }

            // Permitir autoplay de audio/video sin interacción de usuario
            override fun onPermissionRequest(request: PermissionRequest?) {
                request?.grant(request.resources)
            }

            // Bloquear popups a nivel de Chrome client también
            override fun onCreateWindow(
                view: WebView?, isDialog: Boolean,
                isUserGesture: Boolean, resultMsg: android.os.Message?
            ): Boolean = false  // false = no abrir ventana nueva

            override fun getVideoLoadingProgressView(): View? = null
        }
    }

    // ─── CSS cosmético inyectado tras cargar la página ───────────────────────
    private fun injectAdBlockCSS(view: WebView?) {
        // Escapar el CSS para meterlo en JS
        val css = AdBlocker.COSMETIC_CSS
            .replace("\\", "\\\\")
            .replace("'", "\\'")
            .replace("\n", " ")
            .replace("\r", "")
        val js = """
            (function() {
                var existing = document.getElementById('_mspp_adblock');
                if (existing) return;
                var s = document.createElement('style');
                s.id = '_mspp_adblock';
                s.innerHTML = '$css';
                document.head && document.head.appendChild(s);
            })();
        """.trimIndent()
        view?.evaluateJavascript(js, null)
    }

    // ─── Optimizaciones visuales para TV + Desmuteo/Reproducción Automática ──
    private fun optimizeForTV(view: WebView?) {
        val js = """
            (function() {
                // 1. Inyectar CSS para que el video use toda la pantalla y ocultar overlays
                var s = document.createElement('style');
                s.innerHTML =
                    'video { width:100%!important; height:auto!important; max-height:100vh!important; }' +
                    'body { overflow-x:hidden!important; }' +
                    'iframe[src*="player"],iframe[src*="embed"],iframe[src*="stream"]' +
                    '{ width:100%!important; min-height:400px!important; }';
                document.head && document.head.appendChild(s);
                
                /* Cerrar cualquier overlay/interstitial publicitario de fondo que bloquee clicks */
                var overlays = document.querySelectorAll(
                    '[class*="overlay"],[class*="modal"],[class*="interstitial"],[class*="popup"]'
                );
                overlays.forEach(function(el) {
                    var z = parseInt(window.getComputedStyle(el).zIndex);
                    if (z > 100) el.style.display = 'none';
                });
                
                // 2. CRUCIAL: Bucle de Autoplay desmuteado a volumen máximo continuo
                // Evita que los videos carguen "silenciados" y previene tener que hacer clic en los
                // controles de volumen del reproductor web, lo cual inyectaría popups publicitarios.
                var attempts = 0;
                var interval = setInterval(function() {
                    attempts++;
                    if (attempts > 30) { clearInterval(interval); return; } // Ejecuta durante 15 segundos
                    
                    var videos = document.querySelectorAll('video');
                    videos.forEach(function(v) {
                        v.muted = false;
                        v.volume = 1.0;
                        if (v.paused) {
                            v.play().catch(function(e){});
                        }
                    });
                }, 500); // Intenta cada 500ms

                // 3. FILTRADO EXCLUSIVO PARA PARRILLA TV (Oculta todos los canales que no sean MEX o ESP)
                // Oculta dinámicamente del menú desplegable y de las tarjetas del sitio cualquier canal
                // que no corresponda a México o España, logrando un filtrado impecable.
                if (window.location.href.indexOf('parrilla-tv') > -1) {
                    function filterParrilla() {
                        var links = document.querySelectorAll('a[href*="/tv-en-directo/"]');
                        links.forEach(function(link) {
                            var href = link.getAttribute('href');
                            var isMex = href.endsWith('-mex') || href.indexOf('-mex') > -1 || href.indexOf('mex') > -1;
                            var isEsp = href.endsWith('-esp') || href.indexOf('-esp') > -1 || href.endsWith('-espana') || href.indexOf('espana') > -1 || href.indexOf('esp') > -1;
                            
                            if (!isMex && !isEsp) {
                                // Ocultar el enlace directamente
                                link.style.display = 'none';
                                // Si está metido dentro de una tarjeta de canal o div contenedor, ocultarla también
                                var card = link.closest('.channel-card') || link.closest('[class*="card"]');
                                if (card) {
                                    card.style.display = 'none';
                                }
                            }
                        });
                    }
                    filterParrilla();
                    // Ejecutar de forma periódica por si el sitio tiene carga perezosa o AJAX
                    var parrillaInterval = setInterval(filterParrilla, 1000);
                    setTimeout(function() { clearInterval(parrillaInterval); }, 15000);
                }
            })();
        """.trimIndent()
        view?.evaluateJavascript(js, null)
    }

    // ─── Modo incógnito manual ───────────────────────────────────────────────
    private fun clearPrivateData() {
        CookieManager.getInstance().apply {
            removeAllCookies(null)
            flush()
            setAcceptCookie(true)           // necesario para que los players funcionen
            setAcceptThirdPartyCookies(webView, false)  // bloquear cookies de terceros
        }
        WebStorage.getInstance().deleteAllData()
        webView.clearCache(true)
        webView.clearHistory()
        webView.clearFormData()
    }

    // ─── Modo inmersivo ──────────────────────────────────────────────────────
    private fun setImmersiveMode() {
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_FULLSCREEN
            or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        )
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) setImmersiveMode()
    }

    // ─── Teclas del control remoto ───────────────────────────────────────────
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_BACK -> {
                when {
                    customView != null -> {
                        webView.webChromeClient?.onHideCustomView(); true
                    }
                    webView.canGoBack() -> { webView.goBack(); true }
                    else -> false
                }
            }
            KeyEvent.KEYCODE_MENU -> { webView.reload(); true }
            else -> super.onKeyDown(keyCode, event)
        }
    }

    override fun onResume() {
        super.onResume()
        webView.onResume()
        webView.resumeTimers()
        setImmersiveMode()
    }

    override fun onPause() {
        super.onPause()
        webView.onPause()
        webView.pauseTimers()
    }

    override fun onDestroy() {
        webView.destroy()
        super.onDestroy()
    }
}
