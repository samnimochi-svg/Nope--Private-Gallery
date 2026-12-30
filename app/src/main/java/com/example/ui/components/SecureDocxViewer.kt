package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.SystemClock
import android.view.GestureDetector
import android.view.MotionEvent
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import org.json.JSONArray
import android.view.ViewConfiguration
import android.view.VelocityTracker
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.EXCEL_EXTENSIONS
import com.example.R
import com.example.SLIDE_EXTENSIONS
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream

/** 読み込めるファイルの上限（端末のメモリ不足を避ける）。 */
private const val DOCX_MAX_BYTES = 30L * 1024 * 1024
private const val EXCEL_MAX_BYTES = 10L * 1024 * 1024

// 実在しないドメイン。すべての要求をアプリ内で処理し、通信は行わない。
private const val ORIGIN = "https://appassets.androidplatform.net/docx/"

/**
 * ページ単位の表示と移動。Word はページ、PowerPoint はスライド、
 * 区切りの無い Excel は画面1枚分を1ページとして扱う。
 */
private const val PAGING_SCRIPT = """
if(!window.__pg){window.__pg=(function(){
var single=false,cur=0,top=false,bottom=false,still=false;
function els(){var e=document.querySelectorAll('section.docx');
 if(!e.length)e=document.querySelectorAll('#container [data-slide-index]');return Array.from(e);}
function count(){var e=els();return e.length||Math.max(1,Math.ceil(document.documentElement.scrollHeight/innerHeight));}
function report(){document.title='pg:'+cur+':'+count();}
function show(){els().forEach(function(p,i){p.style.zoom='';p.style.position='';p.style.top='';p.style.display=(!single||i===cur)?'':'none';
 if(single&&i===cur){var h=p.offsetHeight,w=p.offsetWidth;
  if(h>innerHeight&&h<w*2)p.style.zoom=(innerHeight-24)/h;
  center(p);}});}
// 画面より短いページは、上下の中央に置く
function center(p){var r=p.getBoundingClientRect(),z=parseFloat(p.style.zoom)||1,
 d=(innerHeight-r.height)/2-(r.top+scrollY);
 if(d>0){p.style.position='relative';p.style.top=(d/z)+'px';}}
addEventListener('resize',function(){if(single){show();report();}});
function go(i){cur=Math.max(0,Math.min(i,count()-1));var e=els();
 if(!e.length)scrollTo(scrollX,cur*innerHeight);
 else if(single){show();scrollTo(0,0);}else e[cur].scrollIntoView();report();}
addEventListener('scroll',function(){var e=els();
 if(!e.length)cur=Math.min(count()-1,Math.round(scrollY/innerHeight));
 else if(!single){cur=0;e.forEach(function(p,i){if(p.getBoundingClientRect().top<innerHeight/2)cur=i;});}
 report();});
return{go:go,
 down:function(){var v=visualViewport,d=document.documentElement;
  still=v.width/d.clientWidth>=0.95;top=v.pageTop<=4;bottom=v.pageTop+v.height>=d.scrollHeight-4;},
 swipe:function(d){if(single&&still&&(d>0?bottom:top))go(cur+d);},mode:function(s){var was=single;single=s;
 if(s||was){show();go(cur);}else report();}};
})();}
"""

private enum class DocxState { LOADING, READY, ERROR }

/** 作り直した後に戻すための、読んでいた位置（文書全体に対する割合）と Excel のシート番号。 */
private class ViewPosition {
    var fraction = 0f
    var sheet = 0
}

/**
 * Word（.docx）、Excel（.xlsx / .xlsm / .xls）、PowerPoint（.pptx / .ppsx / .pptm）の閲覧専用ビューア。
 * アプリに同梱した docx-preview / SheetJS / pptx-renderer を WebView 上で動かして表示する。
 */
@Composable
fun SecureDocxViewer(
    uri: Uri,
    onToggleControls: () -> Unit,
    onZoomStateChanged: (Boolean) -> Unit,
    options: DocumentOptions,
    controlsVisible: Boolean,
    modifier: Modifier = Modifier,
    bottomOverlayPaddingDp: Int = 84,
    onSwipeDrag: (Float) -> Unit = {},
    onSwipeEnd: (Float) -> Unit = {}
) {
    val currentSwipeDrag by rememberUpdatedState(onSwipeDrag)
    val currentSwipeEnd by rememberUpdatedState(onSwipeEnd)
    var activeView by remember(uri) { mutableStateOf<WebView?>(null) }
    var page by remember(uri) { mutableStateOf(0 to 0) }
    var sheetNames by remember(uri) { mutableStateOf(emptyList<String>()) }
    var sheetIndex by rememberSaveable(uri) { mutableIntStateOf(0) }
    var state by remember(uri) {
        val length = uri.path?.let { File(it).length() } ?: 0L
        val limit = if (isSpreadsheet(uri)) EXCEL_MAX_BYTES else DOCX_MAX_BYTES
        mutableStateOf(if (length in 1..limit) DocxState.LOADING else DocxState.ERROR)
    }
    val currentOnToggle by rememberUpdatedState(onToggleControls)
    val currentOnZoom by rememberUpdatedState(onZoomStateChanged)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF121212))
            .testTag("secure_docx_viewer")
    ) {
        if (state != DocxState.ERROR) {
            // 回転や折りたたみの開閉で幅が変わったら WebView を作り直し、新しい幅に合わせる
            val widthDp = LocalConfiguration.current.screenWidthDp
            // 別のファイルへ移動して戻った時も、選んでいたシートを開き直す
            val position = remember(uri) { ViewPosition().apply { sheet = sheetIndex } }
            key(uri, widthDp) {
                DisposableEffect(Unit) {
                    currentOnZoom(false)
                    state = DocxState.LOADING
                    onDispose { }
                }
                AndroidView(
                    factory = { context ->
                        createDocxWebView(
                            context = context,
                            uri = uri,
                            position = position,
                            onSwipeDrag = { currentSwipeDrag(it) },
                            onSwipeEnd = { currentSwipeEnd(it) },
                            onPage = { current, count -> page = current to count },
                            onTap = { currentOnToggle() },
                            onZoom = { currentOnZoom(it) },
                            onResult = { success ->
                                state = if (success) DocxState.READY else DocxState.ERROR
                            }
                        ).also { activeView = it }
                    },
                    onRelease = { it.destroy() },
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                )
            }
        }

        // 読み込み完了後とモード変更時に、表示モードを文書へ反映する
        LaunchedEffect(activeView, state, options.singlePage) {
            if (state == DocxState.READY) {
                activeView?.tag = options.singlePage
                val restore = if (options.singlePage) "__pg.go(${page.first});" else ""
                activeView?.evaluateJavascript(PAGING_SCRIPT + "__pg.mode(${options.singlePage});" + restore, null)
            }
        }

        val hasSheetTabs = sheetNames.size > 1

        // ボタン表示中だけ、文書の先頭と末尾に隠れない分の余白を足す（スクロールで流れ、固定の帯にはならない）
        LaunchedEffect(activeView, state, controlsVisible, options.singlePage, sheetNames) {
            if (state == DocxState.READY) {
                val show = controlsVisible && !options.singlePage
                val top = if (show) 72 else 0
                val bottom = if (show) bottomOverlayPaddingDp + (if (hasSheetTabs) 56 else 0) else 0
                activeView?.let { view ->
                    val widthDp = view.width / view.resources.displayMetrics.density
                    view.evaluateJavascript(
                        "(function(){var k=innerWidth/$widthDp,b=document.body.style,o=parseFloat(b.paddingTop)||0;" +
                            "var y=scrollY;b.paddingTop=($top*k)+'px';b.paddingBottom=($bottom*k)+'px';" +
                            "if(y>0)scrollTo(scrollX,y+$top*k-o);})();",
                        null
                    )
                }
            }
        }

        LaunchedEffect(activeView, state) {
            if (state == DocxState.READY && isSpreadsheet(uri)) {
                activeView?.evaluateJavascript(
                    "Array.from(document.querySelectorAll('#tabs button')).map(function(b){return b.textContent;})"
                ) { json ->
                    runCatching {
                        val array = JSONArray(json)
                        sheetNames = List(array.length()) { array.getString(it) }
                    }
                }
            }
        }

        // シートタブはアプリ側で描くため、表の拡大・縮小に関係なく同じ大きさになる
        if (controlsVisible && state == DocxState.READY && hasSheetTabs) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 12.dp),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .navigationBarsPadding()
                    .fillMaxWidth()
                    .padding(bottom = (bottomOverlayPaddingDp + 56).dp)
            ) {
                itemsIndexed(sheetNames) { index, name ->
                    val selected = index == sheetIndex
                    Text(
                        text = name,
                        color = Color.White,
                        fontSize = 13.sp,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (selected) Color(0xFF2E7D32) else Color(0xE6333333))
                            .clickable {
                                sheetIndex = index
                                activeView?.evaluateJavascript(
                                    "document.querySelectorAll('#tabs button')[$index].click();", null
                                )
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
            }
        }

        DocumentControls(
            scrubberLiftDp = if (hasSheetTabs) 56 else 0,
            visible = controlsVisible && state == DocxState.READY,
            options = options,
            currentPage = page.first,
            pageCount = page.second,
            onJumpToPage = { activeView?.evaluateJavascript("window.__pg&&__pg.go($it);", null) },
            bottomPaddingDp = bottomOverlayPaddingDp
        )

        when (state) {
            DocxState.LOADING -> CircularProgressIndicator(
                color = Color.White,
                modifier = Modifier.align(Alignment.Center)
            )
            DocxState.ERROR -> Text(
                text = stringResource(R.string.text_load_error),
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(32.dp)
            )
            DocxState.READY -> Unit
        }
    }
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
private fun createDocxWebView(
    context: Context,
    uri: Uri,
    position: ViewPosition,
    onSwipeDrag: (Float) -> Unit,
    onSwipeEnd: (Float) -> Unit,
    onPage: (Int, Int) -> Unit,
    onTap: () -> Unit,
    onZoom: (Boolean) -> Unit,
    onResult: (Boolean) -> Unit
): WebView {
    val webView = WebView(context)
    var baseScale = 0f
    var zoomed = false
    var lastTabTime = 0L
    var lastScrollTime = 0L
    var touchStoppedScroll = false
    var restoring = true
    var downX = 0f
    var downY = 0f
    // 0: 未判定、1: 縦スクロール、2: ファイル切替の横スワイプ
    var direction = 0
    var pinched = false
    var multiTouch = false
    var lastX = 0f
    var tracker: VelocityTracker? = null
    val slop = ViewConfiguration.get(context).scaledTouchSlop * 0.75f

    webView.setBackgroundColor(AndroidColor.rgb(0x12, 0x12, 0x12))
    webView.settings.apply {
        javaScriptEnabled = true
        allowFileAccess = false
        allowContentAccess = false
        cacheMode = WebSettings.LOAD_NO_CACHE
        useWideViewPort = true
        loadWithOverviewMode = true
        setSupportZoom(true)
        builtInZoomControls = true
        displayZoomControls = false
    }

    // コピー・共有メニューを出さない
    webView.isLongClickable = false
    webView.isHapticFeedbackEnabled = false
    webView.setOnLongClickListener { true }

    val tapDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                // シートのタブを押した直後は、操作ボタンの表示を切り替えない
                // スクロールの慣性を指で止めた操作は、タップとして扱わない
                if (!touchStoppedScroll && SystemClock.uptimeMillis() - lastTabTime > 800L) onTap()
                return true
            }
        }
    )
    @Suppress("DEPRECATION")
    fun contentPx(): Float = webView.contentHeight * webView.scale
    webView.setOnScrollChangeListener { _, _, scrollY, _, _ ->
        lastScrollTime = SystemClock.uptimeMillis()
        val height = contentPx()
        if (!restoring && height > 0f) position.fraction = scrollY / height
    }
    webView.setOnTouchListener { view, event ->
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            touchStoppedScroll = SystemClock.uptimeMillis() - lastScrollTime < 150L
        }
        tapDetector.onTouchEvent(event)
        // タッチはすべてここで受け、縦は書類のスクロール、横はページャーを直接動かす。
        // 表示中のビューはページ送りで一緒に動くため、座標は画面基準（rawX）を使う。
        val screenEvent = MotionEvent.obtain(event).apply { setLocation(event.rawX, event.rawY) }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                view.parent?.requestDisallowInterceptTouchEvent(true)
                downX = event.rawX
                downY = event.rawY
                direction = 0
                multiTouch = false
                // 指を置いた時点で、ページの端にいるかを記録する
                webView.evaluateJavascript("window.__pg&&__pg.down();", null)
                tracker = VelocityTracker.obtain()
                // ピンチで拡大中かを、その都度ページに確認する
                webView.evaluateJavascript("visualViewport.width/document.documentElement.clientWidth") {
                    pinched = (it.toFloatOrNull() ?: 1f) < 0.95f
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                multiTouch = true
                if (direction == 0) direction = 1
            }
            MotionEvent.ACTION_MOVE -> {
                if (direction == 0) {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (kotlin.math.abs(dx) > slop || kotlin.math.abs(dy) > slop) {
                        if (!pinched && kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
                            direction = 2
                            lastX = event.rawX
                            val cancel = MotionEvent.obtain(event)
                            cancel.action = MotionEvent.ACTION_CANCEL
                            view.onTouchEvent(cancel)
                            cancel.recycle()
                        } else {
                            direction = 1
                        }
                    }
                } else if (direction == 2) {
                    onSwipeDrag(event.rawX - lastX)
                    lastX = event.rawX
                }
            }
        }
        // 単ページ表示では、上下のスワイプで前後のページへ移動する（長いページは端から次へ）
        if (event.actionMasked == MotionEvent.ACTION_UP && direction == 1 && !multiTouch && webView.tag == true) {
            val dx = event.rawX - downX
            val dy = event.rawY - downY
            val distance = 48 * context.resources.displayMetrics.density
            if (kotlin.math.abs(dy) > distance && kotlin.math.abs(dy) > kotlin.math.abs(dx) * 1.2f) {
                webView.evaluateJavascript("window.__pg&&__pg.swipe(${if (dy < 0) 1 else -1});", null)
            }
        }
        tracker?.addMovement(screenEvent)
        screenEvent.recycle()
        val swiping = direction == 2
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            if (swiping) {
                tracker?.computeCurrentVelocity(1000)
                onSwipeEnd(if (event.actionMasked == MotionEvent.ACTION_UP) tracker?.xVelocity ?: 0f else 0f)
            }
            tracker?.recycle()
            tracker = null
        }
        swiping
    }

    webView.webChromeClient = object : WebChromeClient() {
        override fun onReceivedTitle(view: WebView?, title: String?) {
            if (title?.startsWith("pg:") == true) {
                val parts = title.split(':')
                onPage(parts[1].toIntOrNull() ?: 0, parts[2].toIntOrNull() ?: 0)
            }
            if (title == "done") {
                onResult(true)
                if (position.sheet > 0) {
                    webView.evaluateJavascript(
                        "var b=document.querySelectorAll('#tabs button')[${position.sheet}];if(b)b.click();",
                        null
                    )
                }
                // 描画と倍率の調整が終わってから、読んでいた位置へ戻す
                webView.postDelayed({
                    // 画面が切り替わって破棄済みの場合は何もしない
                    if (webView.isAttachedToWindow) {
                        webView.scrollTo(0, (position.fraction * contentPx()).toInt())
                        restoring = false
                        // 表示直後の自動倍率調整を「拡大中」と誤判定しないよう、基準を取り直す
                        @Suppress("DEPRECATION")
                        run { baseScale = webView.scale }
                        zoomed = false
                        onZoom(false)
                    }
                }, 300L)
            }
            if (title == "error") onResult(false)
            if (title?.startsWith("tab:") == true) {
                lastTabTime = SystemClock.uptimeMillis()
                // シートごとに表の幅と倍率が変わるため、拡大判定の基準を取り直す
                baseScale = 0f
                if (zoomed) {
                    zoomed = false
                    onZoom(false)
                }
                position.sheet = title.substringAfterLast(':').toIntOrNull() ?: 0
                webView.postDelayed({
                    @Suppress("DEPRECATION")
                    if (webView.isAttachedToWindow) baseScale = webView.scale
                }, 400L)
            }
        }
    }

    webView.webViewClient = object : WebViewClient() {
        // リンクなどによる画面移動はすべて禁止
        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?) = true

        override fun shouldInterceptRequest(
            view: WebView?,
            request: WebResourceRequest?
        ): WebResourceResponse {
            val url = request?.url?.toString().orEmpty()
            val name = url.removePrefix(ORIGIN)
            return runCatching {
                when (name) {
                    "viewer.html", "sheet.html", "pptx.html" ->
                        response("text/html", context.assets.open("docx/$name"))
                    "viewer.css", "sheet.css", "pptx.css" ->
                        response("text/css", context.assets.open("docx/$name"))
                    "viewer.js", "jszip.min.js", "docx-preview.min.js", "sheet.js", "xlsx.full.min.js", "pptx.bundle.js",
                    "formula.js", "condfmt.js", "chart.js", "docx-extras.js" ->
                        response("application/javascript", context.assets.open("docx/$name"))
                    "document.docx", "document.xlsx", "document.pptx" -> response(
                        "application/octet-stream",
                        File(requireNotNull(uri.path)).inputStream()
                    )
                    else -> blocked()
                }
            }.getOrElse { blocked() }
        }

        override fun onScaleChanged(view: WebView?, oldScale: Float, newScale: Float) {
            // 画面幅に収めた状態（最小の倍率）を基準に、拡大中かを判定する
            if (baseScale == 0f || newScale < baseScale) baseScale = newScale
            val nowZoomed = newScale > baseScale * 1.05f
            if (nowZoomed != zoomed) {
                zoomed = nowZoomed
                onZoom(nowZoomed)
            }
        }
    }

    val page = when {
        isSpreadsheet(uri) -> "sheet.html"
        extensionOf(uri) in SLIDE_EXTENSIONS -> "pptx.html"
        else -> "viewer.html"
    }
    webView.loadUrl(ORIGIN + page)
    return webView
}

private fun extensionOf(uri: Uri): String =
    uri.lastPathSegment?.substringAfterLast('.', "")?.lowercase().orEmpty()

private fun isSpreadsheet(uri: Uri): Boolean = extensionOf(uri) in EXCEL_EXTENSIONS

private fun response(mimeType: String, data: InputStream) = WebResourceResponse(mimeType, "utf-8", data)

private fun blocked() = WebResourceResponse(
    "text/plain",
    "utf-8",
    403,
    "Blocked",
    emptyMap(),
    ByteArrayInputStream(ByteArray(0))
)