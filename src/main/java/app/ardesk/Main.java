package app.ardesk;

import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.hardware.*;
import android.os.*;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import androidx.activity.ComponentActivity;
import androidx.camera.core.*;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import com.google.mediapipe.framework.image.*;
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark;
import com.google.mediapipe.tasks.core.*;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.handlandmarker.*;
import android.speech.*;
import android.provider.MediaStore;
import java.util.*;
import java.util.function.Consumer;
import java.util.concurrent.Executors;

public class Main extends ComponentActivity implements SensorEventListener {
  static class Win { LinearLayout v; WebView web; String id; float yaw, pitch, s = 1; boolean lock; float lx = -999, ly, ls, lr; }
  static class Hand { PointF[] p; PointF c, at, still, ps, sc, st; Path clip; int ver, cv; boolean pinch, done, palmDone; long t0, palmT; int mode; Win w; float x0, y0, yaw0, pitch0; long down; Stroke line; String side = ""; }
  static class Stroke { int color; List<float[]> pts = new ArrayList<>(); }

  final List<Win> wins = new ArrayList<>();
  final Hand[] hands = {new Hand(), new Hand()};
  final List<Stroke> strokes = new ArrayList<>();
  FrameLayout root, world, menu; Win kw; LinearLayout palette, keys, side; FrameLayout eye; WebView eyeWeb; TextView typed; boolean vr; Consumer<String> kbGo; String eyeUrl = "";
  Handler ui = new Handler(Looper.getMainLooper());
  static final String DESK = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36";
  static final String AD = ".ytp-skip-ad-button,.ytp-ad-skip-button,.ytp-ad-skip-button-modern,.ytp-ad-skip-button-container button"; Overlay overlay; PreviewView preview;
  HandLandmarker tracker; Bitmap frame; SharedPreferences prefs;
  float yaw, pitch, roll, base = Float.NaN, d, duoDist, duoScale; Win duo; Hand owner; boolean drawing; int ink = Color.GREEN; long lastTs;

  int dp(float v) { return (int) (v * d); }

  @Override public void onCreate(Bundle b) {
    super.onCreate(b);
    d = getResources().getDisplayMetrics().density;
    prefs = getSharedPreferences("layout", 0);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN);
    root = new FrameLayout(this); preview = new PreviewView(this); world = new FrameLayout(this); overlay = new Overlay(this);
    root.addView(preview); root.addView(world);
    buildWindows(); buildUi();
    root.addView(overlay); setContentView(root);
    if (checkSelfPermission(android.Manifest.permission.CAMERA) == 0) start();
    else requestPermissions(new String[]{android.Manifest.permission.CAMERA, android.Manifest.permission.RECORD_AUDIO, android.Manifest.permission.ACCESS_FINE_LOCATION}, 1);
  }
  @Override public void onRequestPermissionsResult(int c, String[] p, int[] r) {
    super.onRequestPermissionsResult(c, p, r);
    if (c == 1) { if (r.length > 0 && r[0] == 0) start(); else toast("Camera permission is needed"); } else if (c == 2 && r.length > 0 && r[0] == 0) listen();
  }
  void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

  /* ---------- windows ---------- */
  GradientDrawable glass(float r) { GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xC06A47E0, 0xD0101A3A}); g.setCornerRadius(dp(r)); g.setStroke(dp(1), 0x88FFFFFF); return g; }
  GradientDrawable round(int color, float r) { GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(dp(r)); return g; }
  TextView button(String text, Runnable run) {
    TextView t = new TextView(this); t.setText(text); t.setTextColor(Color.WHITE); t.setTextSize(15); t.setGravity(Gravity.CENTER);
    t.setPadding(dp(13), dp(10), dp(13), dp(10)); GradientDrawable bg = round(0x30FFFFFF, 20); bg.setStroke(dp(1), 0x55FFFFFF); t.setBackground(bg); t.setOnClickListener(v -> run.run()); return t;
  }
  TextView icon(String t, Runnable run) { TextView v = button(t, run); v.setMinWidth(dp(40)); v.setPadding(dp(8), dp(6), dp(8), dp(6)); return v; }
  LinearLayout rowW(View... views) {
    LinearLayout l = new LinearLayout(this);
    for (View v : views) { if (v instanceof TextView) { TextView t = (TextView) v; t.setTextSize(13); t.setSingleLine(true); t.setPadding(dp(3), dp(11), dp(3), dp(11)); }
      LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1); p.setMargins(dp(2), dp(3), dp(2), dp(3)); l.addView(v, p); }
    return l;
  }
  LinearLayout row(View... views) {
    LinearLayout l = new LinearLayout(this); l.setGravity(Gravity.CENTER);
    for (View v : views) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2); p.setMargins(dp(3), dp(3), dp(3), dp(3)); l.addView(v, p); }
    return l;
  }
  Win win(String id, int w, int h, float yaw0, float pitch0, boolean open) {
    Win x = new Win(); x.id = id; x.v = new LinearLayout(this); x.v.setOrientation(LinearLayout.VERTICAL);
    x.v.setBackground(glass(20)); x.v.setPadding(dp(8), dp(4), dp(8), 0); x.v.setClickable(true);
    x.yaw = prefs.getFloat(id + "y", yaw0); x.pitch = prefs.getFloat(id + "p", pitch0); x.s = prefs.getFloat(id + "s", 1); x.lock = prefs.getBoolean(id + "l", false);
    TextView title = new TextView(this); title.setText(ic(id) + id); title.setTextColor(Color.WHITE);
    LinearLayout top = row(title, icon("−", () -> x.s = Math.max(.5f, x.s - .15f)), icon("+", () -> x.s = Math.min(2.5f, x.s + .15f)),
      icon("📌", () -> { x.lock = !x.lock; toast(x.lock ? "Locked" : "Unlocked"); }), icon("×", () -> open(x, false)));
    x.v.addView(top);
    x.web = new WebView(this);
    WebSettings s = x.web.getSettings(); s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true); s.setMediaPlaybackRequiresUserGesture(false);
    x.web.setBackgroundColor(0); s.setGeolocationEnabled(true); s.setTextZoom(id.equals("Markets") || id.equals("Clock") || id.startsWith("Hand") ? 100 : 125);
    x.web.addJavascriptInterface(new Object() { @JavascriptInterface public void focus() { ui.post(() -> kbOpen("Search", searchFor(x))); } }, "AR");
    x.web.setWebChromeClient(new WebChromeClient() { @Override public void onGeolocationPermissionsShowPrompt(String o, GeolocationPermissions.Callback cb) { cb.invoke(o, true, false); } });
    x.web.setWebViewClient(new WebViewClient() {
      @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return !r.getUrl().toString().startsWith("http"); }
      @Override public void onPageFinished(WebView v, String u) { v.evaluateJavascript("document.addEventListener('focusin',function(e){if(/INPUT|TEXTAREA/.test(e.target.tagName)){e.target.blur();AR.focus()}},true);var st=document.createElement('style');st.textContent='ytm-mealbar-promo-renderer,ytm-upsell-dialog-renderer,ytm-open-app-promo-renderer,.open-app-button{display:none!important}';document.head.appendChild(st);", null); }
    });
    x.v.addView(x.web, new LinearLayout.LayoutParams(dp(w), dp(h)));
    TextView bar = new TextView(this); bar.setText("▬▬▬"); bar.setTextColor(Color.LTGRAY); bar.setGravity(Gravity.CENTER);
    x.v.addView(bar, new LinearLayout.LayoutParams(-1, dp(26)));
    world.addView(x.v, new FrameLayout.LayoutParams(-2, -2)); wins.add(x);
    x.v.setVisibility(prefs.getBoolean(id + "o", open) ? View.VISIBLE : View.GONE);
    return x;
  }
  void page(Win w, String html) { w.web.loadDataWithBaseURL("https://app.ardesk", "<meta name=viewport content='width=device-width'><body style='margin:0;background:#1c1c1e;color:#fff;font:14px sans-serif'>" + html, "text/html", "utf-8", null); }
  void load(Win w) {
    if (w.id.equals("YouTube")) w.web.loadUrl("https://m.youtube.com/watch?v=aqz-KE-bpKQ");
    else if (w.id.equals("Markets")) w.web.loadUrl("https://s.tradingview.com/widgetembed/?theme=dark&interval=D&symbol=NASDAQ%3ANVDA");
    else if (w.id.equals("Maps")) w.web.loadUrl("https://www.openstreetmap.org/#map=12/19.07/72.88");
    else if (w.id.equals("Spotify")) { StringBuilder b = new StringBuilder("<style>button{margin:3px;padding:9px 13px;border:0;border-radius:18px;background:#3a3a50;color:#fff}</style>");
      for (String l : "37i9dQZF1DXcBWIGoYBM5M:Top hits,37i9dQZF1DX0XUfTFmNBRM:Hindi hits,37i9dQZF1DWWQRwui0ExPn:Lofi,37i9dQZF1DX4sWSpwq3LiO:Piano,37i9dQZF1DX0XUsuxWHRQd:Rap".split(",")) b.append("<button onclick=\"f.src='https://open.spotify.com/embed/playlist/" + l.split(":")[0] + "'\">" + l.split(":")[1] + "</button>");
      page(w, b + "<iframe id=f src='https://open.spotify.com/embed/playlist/37i9dQZF1DXcBWIGoYBM5M' width=100% height=232 frameborder=0 allow='autoplay; encrypted-media'></iframe>"); }
    else if (w.id.equals("Hand controls")) page(w, "<p style='padding:8px;line-height:1.7'><b>Point</b> and hold to click<br><b>Pinch</b> to click, pinch and drag to scroll<br><b>Pinch and hold</b> or pinch the bar to move<br><b>Two hands pinching</b> to resize<br><b>Open palm</b> held still for menu</p>");
    else page(w, "<style>button{margin:4px;padding:12px 18px;border:0;border-radius:18px;background:#4a3fb0;color:#fff;font-size:16px}</style><div style='padding:10px'><h1 id=t></h1><h3 id=w></h3><h2 id=sw>00:00.0</h2><button onclick=go()>Start / Stop</button><button onclick=rs()>Reset</button></div><script>var a=0,b=0,r=false;function go(){r=!r;if(r)b=Date.now()-a}function rs(){r=false;a=0;sw.textContent='00:00.0'}setInterval(function(){t.textContent=new Date().toLocaleTimeString([],{hour:'2-digit',minute:'2-digit'});if(r){a=Date.now()-b;var m=Math.floor(a/60000),s=(a%60000)/1000;sw.textContent=('0'+m).slice(-2)+':'+('0'+s.toFixed(1)).slice(-4)}},100);fetch('https://api.open-meteo.com/v1/forecast?latitude=19.07&longitude=72.88&current=temperature_2m').then(function(x){return x.json()}).then(function(j){w.textContent='Mumbai '+Math.round(j.current.temperature_2m)+'°'})</script>");
  }
  void open(Win w, boolean on) {
    if (on) { if (w.v.getVisibility() != View.VISIBLE) load(w); w.v.setVisibility(View.VISIBLE); w.v.bringToFront(); w.yaw = yaw; w.pitch = pitch; }
    else { w.v.setVisibility(View.GONE); w.web.loadUrl("about:blank"); }
  }
  void js(Win w, String code) { w.web.evaluateJavascript("(()=>{const v=document.querySelector('video');if(v){" + code + "}})()", null); }
  void buildWindows() {
    Win yt = win("YouTube", 520, 290, -14, 0, true);
    win("Markets", 400, 260, 22, 0, true);
    win("Hand controls", 270, 170, 55, 8, false);
    win("Clock", 200, 130, 40, -18, false);
    win("Maps", 500, 290, -50, 0, false);
    win("Spotify", 430, 270, -80, 0, false);
    extras();
    for (Win w : wins) if (w.v.getVisibility() == View.VISIBLE) load(w);
  }

  /* ---------- extra controls, voice, VR ---------- */
  Consumer<String> searchFor(Win w) { return q -> { open0(w); String e = android.net.Uri.encode(q);
    if (w.id.equals("Maps")) w.web.loadUrl("https://www.openstreetmap.org/search?query=" + e);
    else if (w.id.equals("Spotify")) { w.web.getSettings().setUserAgentString(DESK); w.web.loadUrl("https://open.spotify.com/search/" + e); }
    else w.web.loadUrl("https://m.youtube.com/results?search_query=" + e); }; }
  void hideIme() { ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(root.getWindowToken(), 0); }
  final Runnable pump = new Runnable() { public void run() { Hand o = owner; if (o == null || o.mode != 1 || o.sc == null) return;
    o.sc = new PointF(o.sc.x + (o.st.x - o.sc.x) * .4f, o.sc.y + (o.st.y - o.sc.y) * .4f); touch(MotionEvent.ACTION_MOVE, o.down, o.sc); ui.postDelayed(this, 16); } };
  Win find(String id) { for (Win w : wins) if (w.id.equalsIgnoreCase(id)) return w; return null; }
  String ic(String id) { switch (id) { case "YouTube": return "▶ "; case "Spotify": return "🎧 "; case "Maps": return "🗺 "; case "Markets": return "📈 "; case "Clock": return "🕒 "; default: return "✋ "; } }
  void click(Win w, String sel) { w.web.evaluateJavascript("(document.querySelector('" + sel + "')||{click(){}}).click()", null); }
  void scrollBy(Win w, int dir) { w.web.evaluateJavascript("window.scrollBy(0," + dir * 420 + ")", null); }
  void kbOpen(String hint, Consumer<String> go) { kbGo = go; typed.setHint(hint); typed.setText(""); kw.yaw = yaw; kw.pitch = pitch - 13; keys.setVisibility(View.VISIBLE); keys.bringToFront(); }
  void ytSearch(String q) { Win y = find("YouTube"); open0(y); y.web.loadUrl("https://m.youtube.com/results?search_query=" + android.net.Uri.encode(q)); }
  void extras() {
    Win yt = find("YouTube"), mp = find("Maps"), sp = find("Spotify"); int at = yt.v.getChildCount() - 1;
    yt.v.addView(rowW(button("Search", () -> kbOpen("Search YouTube", this::ytSearch)), button("Shorts", () -> yt.web.loadUrl("https://m.youtube.com/shorts")), button("Prev", () -> yt.web.goBack()),
      button("Next", () -> click(yt, ".ytp-next-button")), button("−10s", () -> js(yt, "v.currentTime-=10")), button("Play/Pause", () -> js(yt, "v.paused?v.play():v.pause()")),
      button("+10s", () -> js(yt, "v.currentTime+=10")), button("Sound", () -> js(yt, "v.muted=!v.muted;v.volume=1"))), at);
    yt.v.addView(rowW(button("Skip ad", () -> click(yt, AD)), button("CC", () -> click(yt, ".ytp-subtitles-button")), button("Quality", () -> click(yt, ".ytp-settings-button")),
      button("Speed", () -> js(yt, "v.playbackRate=v.playbackRate>=2?1:v.playbackRate+.25")), button("▲", () -> scrollBy(yt, -1)), button("▼", () -> scrollBy(yt, 1)), button("🥽 VR", () -> setVR(!vr))), at + 1);
    mp.v.addView(rowW(button("Search", () -> kbOpen("Search the map", searchFor(mp))), button("Zoom in", () -> pinch(mp.web, true)), button("Zoom out", () -> pinch(mp.web, false)),
      button("◀", () -> swipe(mp.web, 170, 0)), button("▲", () -> swipe(mp.web, 0, 130)), button("▼", () -> swipe(mp.web, 0, -130)), button("▶", () -> swipe(mp.web, -170, 0))), mp.v.getChildCount() - 1);
    Win mk = find("Markets");
    String[][] sy = {{"AAPL", "NASDAQ:AAPL"}, {"TSLA", "NASDAQ:TSLA"}, {"NVDA", "NASDAQ:NVDA"}, {"Reliance", "BSE:RELIANCE"}, {"Bitcoin", "BINANCE:BTCUSDT"}};
    View[] sb = new View[sy.length]; for (int q = 0; q < sy.length; q++) { final String[] z = sy[q]; sb[q] = button(z[0], () -> mk.web.loadUrl("https://s.tradingview.com/widgetembed/?theme=dark&interval=D&symbol=" + android.net.Uri.encode(z[1]))); }
    mk.v.addView(rowW(sb), mk.v.getChildCount() - 1);
    sp.v.addView(row(button("🔍 Search", () -> kbOpen("Search Spotify", q -> { open0(sp); sp.web.getSettings().setUserAgentString(DESK); sp.web.loadUrl("https://open.spotify.com/search/" + android.net.Uri.encode(q)); })),
      button("Web player", () -> { sp.web.getSettings().setUserAgentString(DESK); sp.web.loadUrl("https://open.spotify.com"); }),
      button("Playlists", () -> { sp.web.getSettings().setUserAgentString(null); load(sp); }), button("▲", () -> scrollBy(sp, -1)), button("▼", () -> scrollBy(sp, 1))), sp.v.getChildCount() - 1);
  }
  void swipe(WebView v, float dx, float dy) {
    float cx = v.getWidth() / 2f, cy = v.getHeight() / 2f; long t0 = SystemClock.uptimeMillis();
    for (int i = 0; i <= 8; i++) { final int k = i; ui.postDelayed(() -> { float f = k / 8f; send(v, t0, k == 0 ? MotionEvent.ACTION_DOWN : k < 8 ? MotionEvent.ACTION_MOVE : MotionEvent.ACTION_UP, 1, cx + dx * f, cy + dy * f, 0); }, k * 22L); }
  }
  void snap() {
    if (frame == null) return; ContentValues cv = new ContentValues(); cv.put(MediaStore.Images.Media.DISPLAY_NAME, "ardesk_" + System.currentTimeMillis() + ".jpg");
    cv.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg"); cv.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/ARDesk");
    try (java.io.OutputStream o = getContentResolver().openOutputStream(getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv))) { frame.compress(Bitmap.CompressFormat.JPEG, 92, o); toast("Saved to Pictures/ARDesk"); } catch (Exception e) { toast("Could not save"); }
  }
  void send(WebView v, long t0, int act, int n, float cx, float cy, float sp) {
    MotionEvent.PointerProperties[] pp = new MotionEvent.PointerProperties[n]; MotionEvent.PointerCoords[] pc = new MotionEvent.PointerCoords[n];
    for (int i = 0; i < n; i++) { pp[i] = new MotionEvent.PointerProperties(); pp[i].id = i; pp[i].toolType = MotionEvent.TOOL_TYPE_FINGER; pc[i] = new MotionEvent.PointerCoords(); pc[i].x = cx + (i == 0 ? -sp : sp); pc[i].y = cy; pc[i].pressure = 1; pc[i].size = 1; }
    MotionEvent e = MotionEvent.obtain(t0, SystemClock.uptimeMillis(), act, n, pp, pc, 0, 0, 1, 1, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0); v.dispatchTouchEvent(e); e.recycle();
  }
  void pinch(WebView v, boolean in) {
    float cx = v.getWidth() / 2f, cy = v.getHeight() / 2f; long t0 = SystemClock.uptimeMillis();
    for (int i = 0; i <= 10; i++) { final int k = i; ui.postDelayed(() -> { float sp = in ? 30 + k * 14 : 170 - k * 14;
      if (k == 0) { send(v, t0, MotionEvent.ACTION_DOWN, 1, cx, cy, sp); send(v, t0, MotionEvent.ACTION_POINTER_DOWN | (1 << 8), 2, cx, cy, sp); }
      else if (k < 10) send(v, t0, MotionEvent.ACTION_MOVE, 2, cx, cy, sp);
      else { send(v, t0, MotionEvent.ACTION_POINTER_UP | (1 << 8), 2, cx, cy, sp); send(v, t0, MotionEvent.ACTION_UP, 1, cx, cy, sp); } }, i * 28L); }
  }
  void listen() {
    if (!SpeechRecognizer.isRecognitionAvailable(this)) { toast("Voice is not available on this phone"); return; }
    if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != 0) { requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, 2); return; }
    SpeechRecognizer sr = SpeechRecognizer.createSpeechRecognizer(this); toast("🎤 Listening…");
    sr.setRecognitionListener(new RecognitionListener() {
      public void onResults(Bundle b) { ArrayList<String> l = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION); if (l != null && !l.isEmpty()) command(l.get(0).toLowerCase().trim()); sr.destroy(); }
      public void onError(int e) { toast("Did not catch that"); sr.destroy(); }
      public void onReadyForSpeech(Bundle p) {} public void onBeginningOfSpeech() {} public void onRmsChanged(float r) {} public void onBufferReceived(byte[] b) {}
      public void onEndOfSpeech() {} public void onPartialResults(Bundle b) {} public void onEvent(int t, Bundle b) {}
    });
    sr.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM));
  }
  void command(String t) {
    toast("“" + t + "”");
    Win yt = find("YouTube"), mp = find("Maps"), sp = find("Spotify");
    String[][] apps = {{"youtube", "YouTube"}, {"you tube", "YouTube"}, {"spotify", "Spotify"}, {"maps", "Maps"}, {"map", "Maps"}, {"stocks", "Markets"}, {"markets", "Markets"}, {"clock", "Clock"}, {"weather", "Clock"}, {"controls", "Hand controls"}, {"help", "Hand controls"}};
    if (t.startsWith("open ") || t.startsWith("close ")) for (String[] a : apps) if (t.endsWith(a[0])) { open(find(a[1]), t.startsWith("open ")); return; }
    String pre = "^(search|find|play|watch|navigate to|directions to|show me)( for)? ";
    if (t.matches(pre + ".*") && t.contains("map")) { open0(mp); mp.web.loadUrl("https://www.openstreetmap.org/search?query=" + android.net.Uri.encode(t.replaceAll(pre, "").replaceAll(" (on|in) (google )?maps?$", ""))); return; }
    if (t.matches(pre + ".*") && t.contains("spotify")) { open0(sp); sp.web.getSettings().setUserAgentString(DESK); sp.web.loadUrl("https://open.spotify.com/search/" + android.net.Uri.encode(t.replaceAll(pre, "").replaceAll(" on spotify$", ""))); return; }
    if (t.matches(pre + ".*")) { ytSearch(t.replaceAll(pre, "").replaceAll(" on youtube$", "")); return; }
    if (t.equals("play") || t.equals("pause") || t.equals("stop")) js(yt, "v.paused?v.play():v.pause()");
    else if (t.contains("skip")) click(yt, AD);
    else if (t.contains("caption") || t.contains("subtitle")) click(yt, ".ytp-subtitles-button");
    else if (t.contains("quality")) click(yt, ".ytp-settings-button");
    else if (t.contains("speed")) js(yt, "v.playbackRate=v.playbackRate>=2?1:v.playbackRate+.25");
    else if (t.contains("mute") || t.contains("sound")) js(yt, "v.muted=!v.muted;v.volume=1");
    else if (t.contains("forward")) js(yt, "v.currentTime+=10");
    else if (t.contains("rewind")) js(yt, "v.currentTime-=10");
    else if (t.contains("short")) { open0(yt); yt.web.loadUrl("https://m.youtube.com/shorts"); }
    else if (t.contains("home")) yt.web.loadUrl("https://m.youtube.com");
    else if (t.contains("back")) yt.web.goBack();
    else if (t.contains("scroll down")) scrollBy(yt, 1); else if (t.contains("scroll up")) scrollBy(yt, -1);
    else if (t.contains("zoom in")) pinch(mp.web, true); else if (t.contains("zoom out")) pinch(mp.web, false);
    else if (t.contains("exit") && t.contains("vr")) setVR(false); else if (t.contains("vr")) setVR(true);
    else if (t.contains("draw")) setDraw(true); else if (t.contains("menu")) menu.setVisibility(View.VISIBLE); else if (t.contains("center")) base = Float.NaN;
    else toast("Unknown command: " + t);
  }
  void setVR(boolean on) {
    vr = on; Win y = wins.get(0); float H = root.getHeight(), sc = on ? .5f : 1f;
    for (View v : new View[]{preview, world, menu}) { v.setPivotX(0); v.setPivotY(H / 2); v.setScaleX(sc); v.setScaleY(sc); }
    side.setVisibility(on ? View.GONE : View.VISIBLE); if (on) setDraw(false);
    if (on) { open0(y); FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(y.v.getWidth(), y.v.getHeight()); eye.setLayoutParams(p); FrameLayout.LayoutParams q = new FrameLayout.LayoutParams(y.web.getWidth(), y.web.getHeight()); q.topMargin = y.web.getTop(); q.leftMargin = y.web.getLeft(); eyeWeb.setLayoutParams(q); eyeUrl = ""; }
    eye.setVisibility(on ? View.VISIBLE : View.GONE); if (!on) eyeWeb.loadUrl("about:blank");
    toast(on ? "VR: YouTube plays in both eyes" : "VR off");
  }
  final Runnable tick = new Runnable() { public void run() {
    Win y = find("YouTube");
    hideIme(); if (y.v.getVisibility() == View.VISIBLE) click(y, AD);
    if (vr) y.web.evaluateJavascript("(()=>{const v=document.querySelector('video');return v?(location.href+'|'+v.currentTime+'|'+v.paused):''})()", s -> {
      if (s == null || s.length() < 6) return; String[] a = s.replace("\"", "").split("\\|"); if (a.length < 3) return;
      if (!a[0].equals(eyeUrl)) { eyeUrl = a[0]; eyeWeb.loadUrl(a[0]); }
      else eyeWeb.evaluateJavascript("(()=>{const v=document.querySelector('video');if(v){v.muted=true;if(Math.abs(v.currentTime-" + a[1] + ")>.8)v.currentTime=" + a[1] + ";" + (a[2].equals("true") ? "v.pause()" : "v.play()") + "}})()", null); });
    ui.postDelayed(this, 1000); } };

  /* ---------- menu, side buttons, palette, keyboard ---------- */
  void add(View v, int w, int h, int gravity) { FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(w, h, gravity); p.setMargins(dp(8), dp(8), dp(8), dp(8)); root.addView(v, p); }
  void buildUi() {
    side = row(button("▦ Menu", () -> menu.setVisibility(View.VISIBLE)), button("🎤 Voice", () -> listen()), button("✎ Draw", () -> setDraw(true)), button("🥽 VR", () -> setVR(!vr)), button("📷 Snap", () -> snap()), button("◎ Recenter", () -> base = Float.NaN));
    side.setOrientation(LinearLayout.VERTICAL); add(side, -2, -2, Gravity.RIGHT | Gravity.CENTER_VERTICAL);
    menu = new FrameLayout(this);
    for (int i = 0; i <= wins.size(); i++) {
      final Win w = i < wins.size() ? wins.get(i) : null; double a = i * 2 * Math.PI / wins.size() - Math.PI / 2;
      TextView t = button(w == null ? "✖ Close" : ic(w.id) + w.id, () -> { if (w != null) open(w, true); menu.setVisibility(View.GONE); });
      t.setBackground(glass(38)); menu.addView(t, new FrameLayout.LayoutParams(dp(76), dp(76), Gravity.CENTER));
      if (w != null) { t.setTranslationX((float) Math.cos(a) * dp(112)); t.setTranslationY((float) Math.sin(a) * dp(112)); }
    }
    menu.setVisibility(View.GONE); add(menu, dp(310), dp(310), Gravity.CENTER);
    palette = new LinearLayout(this); palette.setOrientation(LinearLayout.VERTICAL); palette.setBackground(glass(24)); palette.setPadding(dp(8), dp(8), dp(8), dp(8));
    for (int c : new int[]{0xFF6CFF5A, 0xFFFFD23F, 0xFFFF2E93, 0xFF49E3FF}) {
      View v = new View(this); v.setBackground(round(c, 30)); v.setOnClickListener(x -> ink = c);
      LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(36), dp(36)); p.setMargins(0, dp(3), 0, dp(3)); palette.addView(v, p);
    }
    palette.addView(button("Undo", () -> { if (!strokes.isEmpty()) strokes.remove(strokes.size() - 1); }));
    palette.addView(button("Clear", () -> strokes.clear())); palette.addView(button("Done", () -> setDraw(false)));
    palette.setVisibility(View.GONE); add(palette, -2, -2, Gravity.LEFT | Gravity.CENTER_VERTICAL);
    keys = new LinearLayout(this); keys.setOrientation(LinearLayout.VERTICAL); keys.setBackground(glass(18));
    typed = new TextView(this); typed.setTextColor(Color.WHITE); typed.setTextSize(18); typed.setHint("Search YouTube"); typed.setHintTextColor(Color.GRAY); typed.setPadding(dp(12), dp(4), 0, 0); keys.addView(typed);
    for (String line : new String[]{"1234567890", "qwertyuiop", "asdfghjkl", "zxcvbnm"}) {
      LinearLayout l = new LinearLayout(this); l.setGravity(Gravity.CENTER);
      for (char c : line.toCharArray()) l.addView(button("" + c, () -> typed.append("" + c)), new LinearLayout.LayoutParams(dp(46), dp(42)));
      keys.addView(l);
    }
    keys.addView(row(button("Close", () -> keys.setVisibility(View.GONE)), button("   Space   ", () -> typed.append(" ")),
      button("⌫", () -> { CharSequence s = typed.getText(); if (s.length() > 0) typed.setText(s.subSequence(0, s.length() - 1)); }),
      button("Search", () -> { keys.setVisibility(View.GONE); String q = typed.getText().toString(); typed.setText(""); if (kbGo != null && !q.isEmpty()) kbGo.accept(q); })));
    keys.setVisibility(View.GONE); buildKb();
    eye = new FrameLayout(this); eye.setBackground(glass(20)); eyeWeb = new WebView(this); eyeWeb.getSettings().setJavaScriptEnabled(true); eyeWeb.getSettings().setDomStorageEnabled(true); eyeWeb.getSettings().setMediaPlaybackRequiresUserGesture(false);
    eyeWeb.setWebViewClient(new WebViewClient()); eye.addView(eyeWeb, new FrameLayout.LayoutParams(dp(400), dp(235))); eye.setVisibility(View.GONE); root.addView(eye, new FrameLayout.LayoutParams(-2, -2));
  }
  void buildKb() {
    kw = new Win(); kw.id = "Keyboard"; kw.v = keys; kw.pitch = -12; keys.setPadding(dp(8), dp(4), dp(8), 0);
    TextView ttl = new TextView(this); ttl.setText("⌨ Keyboard"); ttl.setTextColor(Color.WHITE);
    keys.addView(row(ttl, icon("−", () -> kw.s = Math.max(.5f, kw.s - .15f)), icon("+", () -> kw.s = Math.min(2.2f, kw.s + .15f)),
      icon("📌", () -> { kw.lock = !kw.lock; toast(kw.lock ? "Locked" : "Unlocked"); }), icon("×", () -> keys.setVisibility(View.GONE))), 0);
    TextView bar = new TextView(this); bar.setText("▬▬▬"); bar.setTextColor(Color.LTGRAY); bar.setGravity(Gravity.CENTER); keys.addView(bar, new LinearLayout.LayoutParams(-1, dp(26)));
    world.addView(keys, new FrameLayout.LayoutParams(-2, -2));
  }
  void open0(Win w) { w.v.setVisibility(View.VISIBLE); w.v.bringToFront(); }
  void setDraw(boolean on) { drawing = on; palette.setVisibility(on ? View.VISIBLE : View.GONE); }

  /* ---------- camera and hand tracking ---------- */
  HandLandmarker create(Delegate g) {
    return HandLandmarker.createFromOptions(this, HandLandmarker.HandLandmarkerOptions.builder()
      .setBaseOptions(BaseOptions.builder().setModelAssetPath("hand.task").setDelegate(g).build())
      .setRunningMode(RunningMode.LIVE_STREAM).setNumHands(2)
      .setResultListener((r, in) -> { Bitmap bmp = BitmapExtractor.extract(in); runOnUiThread(() -> onHands(r, bmp)); }).build());
  }
  void start() {
    try { tracker = create(Delegate.GPU); } catch (Exception e) { tracker = create(Delegate.CPU); }
    var future = ProcessCameraProvider.getInstance(this);
    future.addListener(() -> {
      try {
        ProcessCameraProvider cp = future.get();
        Preview pv = new Preview.Builder().setTargetAspectRatio(AspectRatio.RATIO_16_9).build();
        pv.setSurfaceProvider(preview.getSurfaceProvider());
        ImageAnalysis an = new ImageAnalysis.Builder().setTargetResolution(new android.util.Size(960, 540))
          .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888).build();
        an.setAnalyzer(Executors.newSingleThreadExecutor(), img -> {
          ImageProxy.PlaneProxy pl = img.getPlanes()[0]; int rs = pl.getRowStride() / 4, iw = img.getWidth(), ih = img.getHeight(); Bitmap bmp = Bitmap.createBitmap(rs, ih, Bitmap.Config.ARGB_8888); pl.getBuffer().rewind(); bmp.copyPixelsFromBuffer(pl.getBuffer()); if (rs != iw) bmp = Bitmap.createBitmap(bmp, 0, 0, iw, ih); int rot = img.getImageInfo().getRotationDegrees();
          if (rot != 0) { Matrix m = new Matrix(); m.postRotate(rot); bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true); }
          img.close();
          long ts = Math.max(lastTs + 1, SystemClock.uptimeMillis()); lastTs = ts;
          tracker.detectAsync(new BitmapImageBuilder(bmp).build(), ts);
        });
        cp.unbindAll(); cp.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, pv, an);
      } catch (Exception e) { toast("Camera failed: " + e.getMessage()); }
    }, getMainExecutor());
  }

  /* ---------- gestures ---------- */
  static float dist(PointF a, PointF b) { return (float) Math.hypot(a.x - b.x, a.y - b.y); }
  float scaleOf(PointF[] p) { return Math.max(dist(p[0], p[9]), dist(p[5], p[17]) * 1.4f); }
  PointF M(PointF c) { return vr ? new PointF(c.x * .5f, root.getHeight() / 2f + (c.y - root.getHeight() / 2f) * .5f) : c; }
  void touch(int action, long down, PointF c) {
    PointF m = M(c); MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, m.x, m.y, 0);
    e.setSource(InputDevice.SOURCE_TOUCHSCREEN); root.dispatchTouchEvent(e); e.recycle(); if (action == MotionEvent.ACTION_UP) ui.postDelayed(this::hideIme, 150);
  }
  Win under(PointF c) {
    if (menu.getVisibility() == View.VISIBLE) return null;
    for (int i = world.getChildCount() - 1; i >= 0; i--) {
      View v = world.getChildAt(i); if (v.getVisibility() != View.VISIBLE) continue;
      float[] p = {c.x, c.y}; Matrix m = new Matrix(); v.getMatrix().invert(m); m.mapPoints(p);
      if (p[0] >= 0 && p[1] >= 0 && p[0] < v.getWidth() && p[1] < v.getHeight()) { if (kw != null && kw.v == v) return kw; for (Win w : wins) if (w.v == v) return w; }
    }
    return null;
  }
  boolean onBar(Win w, PointF c) { float[] p = {c.x, c.y}; Matrix m = new Matrix(); w.v.getMatrix().invert(m); m.mapPoints(p); return p[1] > w.v.getHeight() - dp(34); }
  void onHands(HandLandmarkerResult r, Bitmap bmp) {
    frame = bmp; int W = root.getWidth(), H = root.getHeight();
    float k = Math.max(W / (float) bmp.getWidth(), H / (float) bmp.getHeight()), vw = bmp.getWidth() * k, vh = bmp.getHeight() * k;
    for (int i = 0; i < 2; i++) {
      Hand h = hands[i];
      if (i >= r.landmarks().size()) { release(h, false); h.p = null; h.pinch = false; continue; }
      List<NormalizedLandmark> l = r.landmarks().get(i); PointF[] p = new PointF[21];
      for (int j = 0; j < 21; j++) {
        float x = (W - vw) / 2 + l.get(j).x() * vw, y = (H - vh) / 2 + l.get(j).y() * vh;
        if (h.p != null) { float f = Math.min(1, Math.max(.3f, (float) Math.hypot(x - h.p[j].x, y - h.p[j].y) / dp(30))); x = h.p[j].x + (x - h.p[j].x) * f; y = h.p[j].y + (y - h.p[j].y) * f; }
        p[j] = new PointF(x, y);
      }
      h.p = p; h.ver++; h.side = r.handednesses().get(i).get(0).categoryName().equals("Left") ? "R" : "L"; gesture(h);
    }
    Hand a = hands[0], b = hands[1];
    if (a.p != null && b.p != null && a.pinch && b.pinch && !drawing) {
      if (duo == null) { duo = under(new PointF((a.c.x + b.c.x) / 2, (a.c.y + b.c.y) / 2)); if (duo != null && !duo.lock) { release(a, true); release(b, true); duoDist = dist(a.c, b.c); duoScale = duo.s; } else duo = null; }
      if (duo != null) duo.s = Math.max(.5f, Math.min(2.5f, duoScale * dist(a.c, b.c) / Math.max(1, duoDist)));
    } else duo = null;
  }
  void release(Hand h, boolean cancel) {
    if (owner == h) { touch(cancel ? MotionEvent.ACTION_CANCEL : MotionEvent.ACTION_UP, h.down, h.sc != null ? h.sc : h.c); owner = null; }
    h.mode = 0; h.line = null;
  }
  void gesture(Hand h) {
    PointF[] p = h.p; long now = SystemClock.uptimeMillis(); float size = scaleOf(p), pr = dist(p[4], p[8]) / size;
    boolean was = h.pinch; h.pinch = was ? pr < .55f : pr < .33f;
    h.c = h.pinch ? new PointF((p[4].x + p[8].x) / 2, (p[4].y + p[8].y) / 2) : p[8];
    boolean[] up = new boolean[4]; for (int i = 0; i < 4; i++) up[i] = dist(p[8 + i * 4], p[0]) > dist(p[6 + i * 4], p[0]) * 1.15f;
    if (h.pinch && !was) {
      h.at = h.c; h.ps = h.c; h.down = now; h.w = under(h.c); float px = palette.getRight() + dp(8);
      if (drawing && (palette.getVisibility() != View.VISIBLE || h.c.x > px) && h.c.x < root.getWidth() - dp(90)) { h.mode = 3; h.line = new Stroke(); h.line.color = ink; strokes.add(h.line); }
      else if (h.w != null && onBar(h.w, h.c)) startMove(h);
      else if (owner == null) { h.mode = 1; owner = h; touch(MotionEvent.ACTION_DOWN, h.down, h.c); h.sc = new PointF(h.c.x, h.c.y); h.st = h.sc; ui.postDelayed(pump, 16); }
    }
    if (h.pinch) {
      float ppd = root.getWidth() / 65f; double a = Math.toRadians(roll);
      if (h.mode == 1) {
        if (h.w != null && now - h.down > 600 && dist(h.c, h.ps) < dp(18)) { release(h, true); startMove(h); }
        else h.st = new PointF(h.ps.x + (h.c.x - h.ps.x) * 2f, h.ps.y + (h.c.y - h.ps.y) * 2f);
      } else if (h.mode == 2) {
        float dx = h.c.x - h.x0, dy = h.c.y - h.y0;
        h.w.yaw = h.yaw0 + (float) (dx * Math.cos(a) + dy * Math.sin(a)) / ppd; h.w.pitch = h.pitch0 - (float) (dy * Math.cos(a) - dx * Math.sin(a)) / ppd;
      } else if (h.mode == 3) {
        float dx = h.c.x - root.getWidth() / 2f, dy = h.c.y - root.getHeight() / 2f;
        h.line.pts.add(new float[]{yaw + (float) (dx * Math.cos(a) + dy * Math.sin(a)) / ppd, pitch - (float) (dy * Math.cos(a) - dx * Math.sin(a)) / ppd, Math.max(dp(3), size / 14)});
      }
    } else if (was) release(h, false);
    /* point and hold */
    boolean point = !h.pinch && up[0] && !up[1] && !up[2];
    if (!point || h.at == null || dist(h.c, h.at) > dp(24)) { h.at = h.c; h.t0 = now; h.done = false; }
    else if (!h.done && now - h.t0 > 800 && owner == null) { h.done = true; touch(MotionEvent.ACTION_DOWN, now, h.c); touch(MotionEvent.ACTION_UP, now, h.c); }
    /* open palm */
    boolean palm = !h.pinch && up[0] && up[1] && up[2] && up[3] && dist(p[4], p[5]) > size * .5f;
    if (!palm || h.still == null || dist(p[9], h.still) > dp(22)) { h.still = p[9]; h.palmT = now; h.palmDone = false; }
    else if (!h.palmDone && now - h.palmT > 900) { h.palmDone = true; menu.setVisibility(View.VISIBLE); }
  }
  void startMove(Hand h) { if (h.w == null || h.w.lock) { h.mode = 0; return; } h.mode = 2; h.x0 = h.c.x; h.y0 = h.c.y; h.yaw0 = h.w.yaw; h.pitch0 = h.w.pitch; h.w.v.bringToFront(); }

  /* ---------- gyroscope and drawing ---------- */
  static float wrap(float a) { return ((a % 360) + 540) % 360 - 180; }
  @Override public void onSensorChanged(SensorEvent e) {
    float[] R = new float[9]; SensorManager.getRotationMatrixFromVector(R, e.values);
    float y = (float) Math.toDegrees(Math.atan2(-R[2], -R[5])), p = (float) Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, -R[8]))));
    int sign = getWindowManager().getDefaultDisplay().getRotation() == Surface.ROTATION_270 ? -1 : 1;
    float rl = (float) Math.toDegrees(Math.atan2(-R[7] * sign, R[6] * sign));
    if (Float.isNaN(base)) { base = y; pitch = p; }
    float ty = wrap(y - base), f = Math.min(.8f, .15f + Math.abs(wrap(ty - yaw)) * .15f);
    yaw += wrap(ty - yaw) * f; pitch += (p - pitch) * f; roll += wrap((Math.abs(rl) < 4 ? 0 : rl) - roll) * .2f;
    place();
  }
  @Override public void onAccuracyChanged(Sensor s, int a) {}
  float[] screenOf(float y, float p) {
    float ppd = root.getWidth() / 65f, dx = wrap(y - yaw) * ppd, dy = (pitch - p) * ppd; double a = Math.toRadians(roll);
    return new float[]{root.getWidth() / 2f + (float) (dx * Math.cos(a) - dy * Math.sin(a)), root.getHeight() / 2f + (float) (dx * Math.sin(a) + dy * Math.cos(a))};
  }
  void place() {
    for (Win w : wins) {
      float[] s = screenOf(w.yaw, w.pitch); View v = w.v; float fit = Math.min(1, root.getHeight() / (float) dp(540));
      float tx = s[0] - v.getWidth() / 2f, ty = s[1] - v.getHeight() / 2f, sc = w.s * fit;
      if (Math.abs(tx - w.lx) > .4f || Math.abs(ty - w.ly) > .4f || Math.abs(sc - w.ls) > .002f || Math.abs(roll - w.lr) > .05f) { v.setTranslationX(tx); v.setTranslationY(ty); v.setScaleX(sc); v.setScaleY(sc); v.setRotation(roll); w.lx = tx; w.ly = ty; w.ls = sc; w.lr = roll; }
    }
    if (keys.getVisibility() == View.VISIBLE) { float[] k = screenOf(kw.yaw, kw.pitch); float f = Math.min(1, root.getHeight() / (float) dp(540)) * kw.s;
      keys.setTranslationX(k[0] - keys.getWidth() / 2f); keys.setTranslationY(k[1] - keys.getHeight() / 2f); keys.setScaleX(f); keys.setScaleY(f); keys.setRotation(roll); }
    if (vr) { Win y = wins.get(0); float[] s = screenOf(y.yaw, y.pitch), H = new float[]{root.getHeight()}; float fit = Math.min(1, H[0] / (float) dp(540));
      eye.setVisibility(y.v.getVisibility() == View.VISIBLE ? View.VISIBLE : View.GONE);
      eye.setTranslationX(root.getWidth() / 2f + s[0] * .5f - eye.getWidth() / 2f); eye.setTranslationY(H[0] / 2f + (s[1] - H[0] / 2f) * .5f - eye.getHeight() / 2f);
      eye.setScaleX(y.s * fit * .5f); eye.setScaleY(y.s * fit * .5f); eye.setRotation(roll); }
    overlay.invalidate();
  }

  class Overlay extends View {
    final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    final int[][] bones = {{0,1,2,3,4},{0,5,6,7,8},{5,9,10,11,12},{9,13,14,15,16},{13,17,18,19,20},{0,17}};
    Overlay(Context c) { super(c); paint.setStrokeCap(Paint.Cap.ROUND); }
    @Override protected void onDraw(Canvas c) {
      if (!vr) { scene(c); return; }
      float W = getWidth(), H = getHeight();
      if (frame != null) { float k = Math.max(W / 2 / frame.getWidth(), H / 2 / frame.getHeight()); c.save(); c.clipRect(W / 2, H / 4, W, H * .75f);
        c.translate(W / 2 + (W / 2 - frame.getWidth() * k) / 2, H / 4 + (H / 2 - frame.getHeight() * k) / 2); c.scale(k, k); c.drawBitmap(frame, 0, 0, null); c.restore(); }
      for (float x : new float[]{0, W / 2}) { c.save(); c.translate(x, H / 4); c.scale(.5f, .5f); scene(c); c.restore(); }
      if (keys.getVisibility() == View.VISIBLE) { float[] k = screenOf(kw.yaw, kw.pitch); float f = Math.min(1, H / dp(540)) * kw.s * .5f;
        c.save(); c.translate(W / 2 + k[0] * .5f, H / 2 + (k[1] - H / 2) * .5f); c.rotate(roll); c.scale(f, f); c.translate(-keys.getWidth() / 2f, -keys.getHeight() / 2f); keys.draw(c); c.restore(); }
      Win y = wins.get(0);
      if (y.v.getVisibility() == View.VISIBLE) { float[] k = screenOf(y.yaw, y.pitch); float f = Math.min(1, H / dp(540)) * y.s * .5f;
        c.save(); c.translate(W / 2 + k[0] * .5f, H / 2 + (k[1] - H / 2) * .5f); c.rotate(roll); c.scale(f, f); c.translate(-y.v.getWidth() / 2f, -y.v.getHeight() / 2f);
        for (int i = 0; i < y.v.getChildCount(); i++) { View ch = y.v.getChildAt(i); if (ch == y.web) continue; c.save(); c.translate(ch.getLeft(), ch.getTop()); ch.draw(c); c.restore(); }
        c.restore(); }
      if (menu.getVisibility() == View.VISIBLE) { c.save(); c.translate(W * .75f, H / 2); c.scale(.5f, .5f); c.translate(-menu.getWidth() / 2f, -menu.getHeight() / 2f); menu.draw(c); c.restore(); }
    }
    void scene(Canvas c) {
      paint.setStyle(Paint.Style.STROKE);
      for (Stroke s : strokes) for (int i = 1; i < s.pts.size(); i++) {
        float[] a = screenOf(s.pts.get(i - 1)[0], s.pts.get(i - 1)[1]), b = screenOf(s.pts.get(i)[0], s.pts.get(i)[1]);
        paint.setColor(s.color); paint.setAlpha(80); paint.setStrokeWidth(s.pts.get(i)[2] * 2.4f); c.drawLine(a[0], a[1], b[0], b[1], paint);
        paint.setAlpha(255); paint.setStrokeWidth(s.pts.get(i)[2]); c.drawLine(a[0], a[1], b[0], b[1], paint);
      }
      for (Hand h : hands) {
        if (h.p == null || frame == null) continue;
        PointF[] p = h.p; float u = scaleOf(p); Path clip = h.clip; if (clip == null || h.cv != h.ver) { clip = new Path();
        for (int f = 0; f < 5; f++) for (int i = 1; i < bones[f].length; i++) capsule(clip, p[bones[f][i - 1]], p[bones[f][i]], u * (f == 0 ? .17f : .13f));
        for (int j : new int[]{1, 5, 9, 13, 17}) capsule(clip, p[0], p[j], u * .2f);
        capsule(clip, p[0], new PointF(p[0].x * 1.8f - p[9].x * .8f, p[0].y * 1.8f - p[9].y * .8f), u * .3f); h.clip = clip; h.cv = h.ver; }
        float k = Math.max(getWidth() / (float) frame.getWidth(), getHeight() / (float) frame.getHeight());
        c.save(); c.clipPath(clip); c.translate((getWidth() - frame.getWidth() * k) / 2, (getHeight() - frame.getHeight() * k) / 2); c.scale(k, k);
        paint.setAlpha(255); c.drawBitmap(frame, 0, 0, paint); c.restore();
        paint.setColor(0xDDFFFFFF); paint.setStrokeWidth(dp(2));
        for (int[] b : bones) for (int i = 1; i < b.length; i++) c.drawLine(p[b[i - 1]].x, p[b[i - 1]].y, p[b[i]].x, p[b[i]].y, paint);
        paint.setStyle(Paint.Style.FILL); for (PointF q : p) c.drawCircle(q.x, q.y, dp(3), paint);
        paint.setStyle(Paint.Style.STROKE); paint.setColor(0xFF49E3FF); paint.setStrokeWidth(dp(3)); c.drawCircle(h.c.x, h.c.y, dp(h.pinch ? 6 : 11), paint);
        paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF49E3FF); c.drawCircle(p[0].x, p[0].y + dp(18), dp(11), paint);
        paint.setColor(Color.BLACK); paint.setTextSize(dp(13)); paint.setTextAlign(Paint.Align.CENTER); c.drawText(h.side, p[0].x, p[0].y + dp(23), paint);
        paint.setStyle(Paint.Style.STROKE); paint.setColor(0xFF49E3FF); paint.setStrokeWidth(dp(3));
        long held = SystemClock.uptimeMillis() - h.t0;
        if (!h.pinch && !h.done && held > 150 && held < 800) c.drawArc(h.c.x - dp(18), h.c.y - dp(18), h.c.x + dp(18), h.c.y + dp(18), -90, held * .45f, false, paint);
      }
    }
    void capsule(Path path, PointF a, PointF b, float r) { for (int i = 0; i <= 5; i++) path.addCircle(a.x + (b.x - a.x) * i / 5, a.y + (b.y - a.y) * i / 5, r, Path.Direction.CW); }
  }

  /* ---------- lifecycle ---------- */
  @Override protected void onResume() {
    super.onResume(); ui.postDelayed(tick, 1000); SensorManager m = (SensorManager) getSystemService(SENSOR_SERVICE);
    m.registerListener(this, m.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR), SensorManager.SENSOR_DELAY_GAME);
    for (Win w : wins) w.web.onResume();
  }
  @Override protected void onPause() {
    super.onPause(); ui.removeCallbacks(tick); ((SensorManager) getSystemService(SENSOR_SERVICE)).unregisterListener(this);
    SharedPreferences.Editor e = prefs.edit();
    for (Win w : wins) { w.web.onPause(); e.putFloat(w.id + "y", w.yaw).putFloat(w.id + "p", w.pitch).putFloat(w.id + "s", w.s).putBoolean(w.id + "l", w.lock).putBoolean(w.id + "o", w.v.getVisibility() == View.VISIBLE); }
    e.apply();
  }
}
