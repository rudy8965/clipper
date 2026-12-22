package id.racik.editor.editor

import android.content.Intent
import android.net.Uri
import android.view.LayoutInflater
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import id.racik.editor.R
import id.racik.editor.data.Gudang
import id.racik.editor.media.Pengekspor
import id.racik.editor.model.Klip
import id.racik.editor.model.Proyek
import id.racik.editor.ui.Ik
import id.racik.editor.ui.LayarGaleri
import id.racik.editor.ui.Pilihan
import id.racik.editor.ui.T
import id.racik.editor.ui.TombolUtama
import id.racik.editor.ui.Warna
import id.racik.editor.ui.formatWaktu
import java.util.concurrent.Executors
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private val penyimpan = Executors.newSingleThreadExecutor()

private sealed interface StatusEkspor {
    data class Jalan(val persen: Int) : StatusEkspor
    data class Selesai(val uri: Uri) : StatusEkspor
    data class Gagal(val pesan: String) : StatusEkspor
}

private fun keItemPemutar(k: Klip): MediaItem {
    val b = MediaItem.Builder().setUri(k.uri).setMediaId(k.id)
    if (k.foto) {
        b.setImageDurationMs(k.panjangMs).setMimeType(k.mime)
    } else {
        b.setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(k.mulaiMs)
                .setEndPositionMs(k.akhirMs)
                .build()
        )
    }
    return b.build()
}

@Composable
fun LayarEditor(awal: Proyek, onKeluar: () -> Unit) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val state = remember(awal.id) {
        EditorState(awal) { p -> penyimpan.execute { runCatching { Gudang.simpan(ctx.applicationContext, p) } } }
    }
    val proyek = state.proyek

    val player = remember { ExoPlayer.Builder(ctx).build() }
    // pemutar musik latar untuk pratinjau, mengikuti garis putar
    val pemutarMusik = remember { ExoPlayer.Builder(ctx).build().apply { repeatMode = Player.REPEAT_MODE_ALL } }
    var main by remember { mutableStateOf(false) }
    var layarPenuh by remember { mutableStateOf(false) }
    var tambah by remember { mutableStateOf(awal.klip.isEmpty()) }
    var tambahOverlay by remember { mutableStateOf(false) }
    var merekam by remember { mutableStateOf(false) }
    val suaraMain = remember { HashMap<String, android.media.MediaPlayer>() }
    var lembarEkspor by remember { mutableStateOf(false) }
    var ekspor by remember { mutableStateOf<StatusEkspor?>(null) }
    val pengekspor = remember { Pengekspor(ctx.applicationContext) }
    val scroll = rememberScrollState()
    val diseret by scroll.interactionSource.collectIsDraggedAsState()

    fun pxPerDetik() = state.dpPerDetik * density.density

    fun terapkanParameter() {
        val k = state.proyek.klip.getOrNull(player.currentMediaItemIndex) ?: return
        val s = if (k.foto) 1f else k.kecepatan
        player.playbackParameters = PlaybackParameters(s, if (k.foto || k.jagaNada) 1f else s)
        val redam = if (state.proyek.musik?.kecilkanAsli == true) 0.35f else 1f
        player.volume = if (k.foto || merekam) 0f else (k.volume * redam).coerceIn(0f, 1f)
    }

    fun cari(t: Long) {
        val (i, lokal) = state.klipDi(t) ?: return
        val k = state.proyek.klip[i]
        val media = if (k.foto) lokal else (lokal * k.kecepatan).toLong()
        if (i < player.mediaItemCount) player.seekTo(i, media)
    }

    fun posisiGlobal(): Long {
        val i = player.currentMediaItemIndex
        val k = state.proyek.klip.getOrNull(i) ?: return 0
        val lokal = if (k.foto) player.currentPosition else (player.currentPosition / k.kecepatan).toLong()
        return (state.awalKlip(i) + lokal.coerceAtMost(k.tampilMs)).coerceIn(0, state.proyek.durasiMs)
    }

    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                main = isPlaying
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                terapkanParameter()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    player.pause()
                    state.waktuMs = state.proyek.durasiMs
                }
            }
        }
        player.addListener(l)
        onDispose {
            player.removeListener(l)
            player.release()
            pemutarMusik.release()
            suaraMain.values.forEach { runCatching { it.release() } }
            pengekspor.batal()
            view.keepScreenOn = false
        }
    }

    // susun ulang daftar putar bila potongan media berubah
    val tandaMedia = proyek.klip.map { listOf(it.id, it.uri, it.mulaiMs, it.akhirMs) }
    LaunchedEffect(tandaMedia) {
        val t = state.waktuMs
        val lanjut = player.playWhenReady
        player.setMediaItems(proyek.klip.map { keItemPemutar(it) })
        player.prepare()
        cari(t)
        terapkanParameter()
        player.playWhenReady = lanjut && proyek.klip.isNotEmpty()
    }
    LaunchedEffect(proyek) { terapkanParameter() }
    val musik = proyek.musik
    LaunchedEffect(musik?.uri) {
        pemutarMusik.stop()
        if (musik != null) {
            pemutarMusik.setMediaItem(MediaItem.fromUri(musik.uri))
            pemutarMusik.prepare()
        } else pemutarMusik.clearMediaItems()
    }
    LaunchedEffect(musik?.volume) { pemutarMusik.volume = (musik?.volume ?: 0f).coerceIn(0f, 1f) }
    LaunchedEffect(main, musik?.uri) {
        val m = state.proyek.musik
        if (main && m != null && m.durasiMs > 0) {
            pemutarMusik.seekTo(state.waktuMs % m.durasiMs)
            pemutarMusik.play()
        } else pemutarMusik.pause()
    }

    // putar: timeline mengikuti garis putar
    LaunchedEffect(main) {
        var lalu = state.waktuMs
        if (!main) {
            suaraMain.values.forEach { runCatching { it.release() } }
            suaraMain.clear()
        }
        while (main) {
            withFrameNanos { }
            val t = posisiGlobal()
            // pratinjau rekaman dan efek suara: mulai saat garis putar melewati awalnya
            if (!merekam) for (sx in state.proyek.suara) {
                if (sx.mulaiMs in (lalu + 1)..t || (lalu == t && sx.mulaiMs == t)) {
                    suaraMain.remove(sx.id)?.let { runCatching { it.release() } }
                    runCatching {
                        android.media.MediaPlayer().apply {
                            setDataSource(ctx, Uri.parse(sx.uri)); prepare()
                            val v = sx.volume.coerceIn(0f, 1f); setVolume(v, v); start()
                        }
                    }.getOrNull()?.let { suaraMain[sx.id] = it }
                }
            }
            lalu = t
            state.waktuMs = t
            scroll.scrollTo((t / 1000f * pxPerDetik()).toInt())
        }
    }
    // geser timeline: pratinjau ikut
    LaunchedEffect(Unit) {
        snapshotFlow { scroll.value }.collect { v ->
            if (!player.isPlaying) {
                val t = (v / pxPerDetik() * 1000f).toLong().coerceIn(0, state.proyek.durasiMs)
                if (abs(t - state.waktuMs) > 2) {
                    state.waktuMs = t
                    cari(t)
                }
            }
        }
    }
    LaunchedEffect(diseret) {
        if (diseret) player.pause()
        player.setSeekParameters(if (diseret) SeekParameters.CLOSEST_SYNC else SeekParameters.EXACT)
        if (!diseret) cari(state.waktuMs)
    }
    // perbesar/perkecil: jaga posisi waktu
    LaunchedEffect(state.dpPerDetik, proyek.durasiMs) {
        if (!main) scroll.scrollTo((state.waktuMs / 1000f * pxPerDetik()).toInt())
    }

    fun toast(s: String) = Toast.makeText(ctx, s, Toast.LENGTH_SHORT).show()

    BackHandler {
        when {
            ekspor is StatusEkspor.Jalan -> Unit
            ekspor != null -> ekspor = null
            lembarEkspor -> lembarEkspor = false
            state.panel != null -> state.panel = null
            layarPenuh -> layarPenuh = false
            else -> onKeluar()
        }
    }

    Box(Modifier.fillMaxSize().background(Warna.Latar)) {
        Column(Modifier.fillMaxSize()) {
            // bilah atas
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(36.dp).clip(CircleShape).clickable { onKeluar() }, contentAlignment = Alignment.Center) {
                    Ik("x", 26.dp)
                }
                Spacer(Modifier.weight(1f))
                Row(
                    Modifier
                        .clip(RoundedCornerShape(17.dp))
                        .background(Warna.P2)
                        .clickable { lembarEkspor = true }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    T("${labelResolusi(proyek.resolusi)} · ${proyek.fps}", 13, FontWeight.Bold)
                    Spacer(Modifier.width(4.dp))
                    Ik("down", 16.dp, Warna.Teks2)
                }
                Spacer(Modifier.width(12.dp))
                TombolUtama("Ekspor", tinggi = 34.dp, ukuranTeks = 14, aktif = proyek.klip.isNotEmpty()) {
                    player.pause(); lembarEkspor = true
                }
            }

            // pratinjau
            Pratinjau(
                player = player,
                state = state,
                proyek = proyek,
                klip = state.klipDi(state.waktuMs)?.let { proyek.klip[it.first] },
                modifier = Modifier.weight(1f).fillMaxWidth(),
                onKetuk = {
                    if (proyek.klip.isEmpty()) return@Pratinjau
                    if (player.isPlaying) player.pause() else {
                        if (state.waktuMs >= proyek.durasiMs - 50) { state.waktuMs = 0; cari(0) }
                        player.play()
                    }
                },
            )

            // kontrol
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    T(formatWaktu(state.waktuMs), 13, FontWeight.Bold)
                    T(" / ${formatWaktu(proyek.durasiMs)}", 13, FontWeight.Medium, Warna.Teks3)
                }
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(Warna.P2).clickable {
                        if (proyek.klip.isEmpty()) return@clickable
                        if (player.isPlaying) player.pause() else {
                            if (state.waktuMs >= proyek.durasiMs - 50) { state.waktuMs = 0; cari(0) }
                            player.play()
                        }
                    },
                    contentAlignment = Alignment.Center,
                ) { Ik(if (main) "pause" else "play", 20.dp) }
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    TombolIkon("undo", state.bisaUndo) { state.undo() }
                    TombolIkon("redo", state.bisaRedo) { state.redo() }
                    TombolIkon("full", true) { layarPenuh = !layarPenuh }
                }
            }

            if (!layarPenuh) {
                Timeline(
                    state = state,
                    scroll = scroll,
                    onTambah = { player.pause(); tambah = true },
                    modifier = Modifier.height(236.dp),
                )
                val k = state.klipDipilih
                val panel = when (state.panel) {
                    Panel.KECEPATAN, Panel.VOLUME -> if (k != null && !k.foto) state.panel else null
                    Panel.URUTAN, Panel.FILTER, Panel.TRANSISI, Panel.ALAT, Panel.POTONG -> if (k != null) state.panel else null
                    Panel.KURVA -> if (k != null && !k.foto) state.panel else null
                    else -> state.panel
                }
                when {
                    panel == Panel.KECEPATAN && k != null -> PanelKecepatan(state, k) { state.panel = null }
                    panel == Panel.VOLUME && k != null -> PanelVolume(state, k) { state.panel = null }
                    panel == Panel.URUTAN && k != null -> PanelUrutan(state, k) { state.panel = null }
                    panel == Panel.RASIO -> PanelRasio(state) { state.panel = null }
                    panel == Panel.TEKS -> PanelTeks(state) { state.panel = null }
                    panel == Panel.SUBTITLE -> PanelSubtitle(state, onTutup = { state.panel = null }) { t ->
                        player.pause(); state.waktuMs = t; cari(t)
                        scope.launch { scroll.scrollTo((t / 1000f * pxPerDetik()).toInt()) }
                    }
                    panel == Panel.MUSIK -> PanelMusik(state) { state.panel = null }
                    panel == Panel.FILTER && k != null -> PanelFilter(state, k) { state.panel = null }
                    panel == Panel.TRANSISI && k != null -> PanelTransisi(state, k) { state.panel = null }
                    panel == Panel.STIKER -> PanelStiker(state) { state.panel = null }
                    panel == Panel.OVERLAY -> PanelOverlay(state, onTambah = { player.pause(); tambahOverlay = true }) { state.panel = null }
                    panel == Panel.ALAT && k != null -> PanelAlat(state, k, onJeda = { player.pause() }) { state.panel = null }
                    panel == Panel.KURVA && k != null -> PanelKurva(state, k) { state.panel = Panel.ALAT }
                    panel == Panel.POTONG && k != null -> PanelPotong(state, k) { state.panel = Panel.ALAT }
                    panel == Panel.REKAM -> PanelRekam(state, onPutar = { on ->
                        merekam = on
                        terapkanParameter()
                        if (on) player.play() else player.pause()
                    }) { state.panel = null }
                    panel == Panel.EFEK_SUARA -> PanelEfekSuara(state) { state.panel = null }
                    panel == Panel.SAMPUL -> PanelSampul(state) { state.panel = null }
                    panel == Panel.AI -> PanelAI(state, onJeda = { player.pause() }) { state.panel = null }
                    panel == Panel.TEMPLATE -> PanelTemplate(state) { state.panel = null }
                    else -> BilahAlat(state, onPisah = {
                        player.pause()
                        if (!state.pisah()) toast("Geser garis putih ke tengah klip untuk memisah")
                    }, toast = ::toast)
                }
            }
        }

        // lembar ekspor
        AnimatedVisibility(lembarEkspor, enter = fadeIn(), exit = fadeOut()) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f))
                    .clickable(remember { MutableInteractionSource() }, null) { lembarEkspor = false }
            )
        }
        AnimatedVisibility(
            lembarEkspor,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it },
            exit = slideOutVertically { it },
        ) {
            LembarEkspor(state) {
                lembarEkspor = false
                player.pause()
                view.keepScreenOn = true
                ekspor = StatusEkspor.Jalan(0)
                pengekspor.mulai(
                    state.proyek, state.proyek.resolusi, state.proyek.fps,
                    onProgres = { ekspor = StatusEkspor.Jalan(it) },
                    onSelesai = { ekspor = StatusEkspor.Selesai(it); view.keepScreenOn = false },
                    onGagal = { ekspor = StatusEkspor.Gagal(it); view.keepScreenOn = false },
                )
            }
        }

        ekspor?.let { st ->
            LayarProses(
                st,
                onBatal = { pengekspor.batal(); ekspor = null; view.keepScreenOn = false },
                onTutup = { ekspor = null },
                onBagikan = { uri ->
                    runCatching {
                        ctx.startActivity(
                            Intent.createChooser(
                                Intent(Intent.ACTION_SEND).setType("video/mp4")
                                    .putExtra(Intent.EXTRA_STREAM, uri)
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                                "Bagikan video",
                            )
                        )
                    }
                },
            )
        }

        if (tambahOverlay) {
            LayarGaleri(
                onTutup = { tambahOverlay = false },
                onSelesai = { daftar ->
                    tambahOverlay = false
                    daftar.firstOrNull()?.let { state.tambahOverlay(it); state.panel = Panel.OVERLAY }
                },
            )
        }
        if (tambah) {
            LayarGaleri(
                onTutup = {
                    tambah = false
                    if (state.proyek.klip.isEmpty()) onKeluar()
                },
                onSelesai = { daftar ->
                    tambah = false
                    state.tambahKlip(daftar)
                },
            )
        }
    }
}

@Composable
private fun TombolIkon(ikon: String, aktif: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).clickable(enabled = aktif, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Ik(ikon, 22.dp, if (aktif) Warna.Teks else Warna.Teks3) }
}

fun labelResolusi(r: Int) = when (r) {
    1440 -> "2K"
    2160 -> "4K"
    else -> "${r}p"
}

@Composable
private fun Pratinjau(player: ExoPlayer, state: EditorState, proyek: Proyek, klip: Klip?, modifier: Modifier, onKetuk: () -> Unit) {
    BoxWithConstraints(
        modifier
            .background(Color(0xFF060608))
            .clickable(remember { MutableInteractionSource() }, null, onClick = onKetuk),
        contentAlignment = Alignment.Center,
    ) {
        val r = proyek.rasioNyata
        val maksW = maxWidth - 24.dp
        val maksH = maxHeight - 16.dp
        val (w, h) = if (maksW / maksH > r) (maksH * r) to maksH else maksW to (maksW / r)
        val rot = klip?.rotasi ?: 0
        val miring = rot % 180 != 0
        val wv = w.value
        val hv = h.value
        val skala = if (!miring) 1f else if (proyek.penuhi) max(wv / hv, hv / wv) else min(wv / hv, hv / wv)
        // perkiraan efek klip untuk pratinjau (hasil sebenarnya dibuat shader saat ekspor)
        val matriks = klip?.let { matriksWarna(it) }
        val lokal = state.klipDi(state.waktuMs)?.second ?: 0L
        val q = if (klip != null && klip.tampilMs > 0) (lokal.toFloat() / klip.tampilMs).coerceIn(0f, 1f) else 0f
        val m = q * q * (3 - 2 * q)
        var zoomS = 1f
        var zoomX = 0f
        when (klip?.zoom) {
            id.racik.editor.model.ZoomKlip.MASUK -> zoomS = 1f + 0.16f * m
            id.racik.editor.model.ZoomKlip.KELUAR -> zoomS = 1.16f - 0.16f * m
            id.racik.editor.model.ZoomKlip.KIRI -> { zoomS = 1.14f; zoomX = -(0.05f - 0.1f * m) }
            id.racik.editor.model.ZoomKlip.KANAN -> { zoomS = 1.14f; zoomX = -(-0.05f + 0.1f * m) }
            else -> {}
        }
        val pc = klip?.potong
        val cropS = if (pc == null || pc.kosong) 1f else 1f / min(1f - pc.kiri - pc.kanan, 1f - pc.atas - pc.bawah).coerceAtLeast(0.1f)
        val cropX = if (pc == null) 0f else (pc.kanan - pc.kiri) / 2f
        val cropY = if (pc == null) 0f else (pc.bawah - pc.atas) / 2f
        val cermin = if (klip?.cermin == true) -1f else 1f
        val efekLapis = Modifier.graphicsLayer {
            scaleX = zoomS * cropS * cermin
            scaleY = zoomS * cropS
            translationX = (zoomX * zoomS + cropX * cropS) * size.width
            translationY = cropY * cropS * size.height
        }
        Box(Modifier.size(w, h).clipToBounds().background(Color.Black)) {
            Box(Modifier.fillMaxSize().then(efekLapis)) {
            AndroidView(
                factory = { c ->
                    (LayoutInflater.from(c).inflate(R.layout.pemutar, null) as PlayerView).also { it.player = player }
                },
                update = {
                    it.resizeMode = if (proyek.penuhi) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
                    if (android.os.Build.VERSION.SDK_INT >= 31) {
                        it.setRenderEffect(matriks?.let { mx ->
                            android.graphics.RenderEffect.createColorFilterEffect(android.graphics.ColorMatrixColorFilter(mx))
                        })
                    }
                },
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    rotationZ = rot.toFloat()
                    scaleX = skala
                    scaleY = skala
                },
            )
            if (klip != null && klip.foto) {
                AsyncImage(
                    model = Uri.parse(klip.uri),
                    contentDescription = null,
                    contentScale = if (proyek.penuhi) ContentScale.Crop else ContentScale.Fit,
                    colorFilter = matriks?.let { androidx.compose.ui.graphics.ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix(it.array)) },
                    modifier = Modifier.fillMaxSize().background(Color.Black).graphicsLayer {
                        rotationZ = rot.toFloat()
                        scaleX = skala
                        scaleY = skala
                    },
                )
            }
            }
            if (proyek.klip.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    T("Tambah video dengan tombol +", 13, FontWeight.Medium, Warna.Teks3)
                }
            } else {
                LapisPratinjau(state, Modifier.fillMaxSize(), onKetuk)
            }
        }
    }
}

private data class Alat(val ikon: String, val label: String, val aksi: () -> Unit)

@Composable
private fun BilahAlat(state: EditorState, onPisah: () -> Unit, toast: (String) -> Unit) {
    val alat = listOf(
        Alat("wand", "AI") { state.lepasPilihanLapis(); state.panel = Panel.AI },
        Alat("layers", "Template") { state.panel = Panel.TEMPLATE },
        Alat("teks", "Teks") {
            state.dipilih = null
            if (state.lapisDipilih == null) {
                val aktif = id.racik.editor.media.GambarLapis.tekstAktif(state.proyek, state.waktuMs).lastOrNull()
                if (aktif != null) state.teksDipilih = aktif.id else state.tambahTeks()
            }
            state.panel = Panel.TEKS
        },
        Alat("cc", "Subtitle") { state.panel = Panel.SUBTITLE },
        Alat("musik", "Musik") { state.panel = Panel.MUSIK },
        Alat("filter", "Filter") {
            if (state.pastikanPilihan() == null) toast("Belum ada klip") else state.panel = Panel.FILTER
        },
        Alat("transisi", "Transisi") {
            val k = state.pastikanPilihan()
            if (k == null) toast("Belum ada klip")
            else {
                // sambungan terdekat dengan garis putar
                val i = state.proyek.klip.indexOfFirst { it.id == k.id }
                if (i == 0 && state.proyek.klip.size > 1) state.dipilih = state.proyek.klip[1].id
                state.panel = Panel.TRANSISI
            }
        },
        Alat("stiker", "Stiker") { state.lepasPilihanLapis(); state.panel = Panel.STIKER },
        Alat("overlay", "Overlay") { state.lepasPilihanLapis(); state.panel = Panel.OVERLAY },
        Alat("sliders", "Edit klip") {
            if (state.pastikanPilihan() == null) toast("Belum ada klip") else state.panel = Panel.ALAT
        },
        Alat("mic", "Rekam") { state.lepasPilihanLapis(); state.panel = Panel.REKAM },
        Alat("sfx", "Efek suara") { state.lepasPilihanLapis(); state.panel = Panel.EFEK_SUARA },
        Alat("sampul", "Sampul") { state.panel = Panel.SAMPUL },
        Alat("split", "Pisah", onPisah),
        Alat("speed", "Kecepatan") {
            val k = state.pastikanPilihan()
            if (k == null) toast("Belum ada klip") else if (k.foto) toast("Kecepatan hanya untuk video") else state.panel = Panel.KECEPATAN
        },
        Alat("vol", "Volume") {
            val k = state.pastikanPilihan()
            if (k == null) toast("Belum ada klip") else if (k.foto) toast("Foto tidak punya suara") else state.panel = Panel.VOLUME
        },
        Alat("ratio", "Rasio") { state.panel = Panel.RASIO },
        Alat("rotate", "Putar") { state.putar() },
        Alat("dup", "Duplikat") { state.duplikat() },
        Alat("order", "Urutan") { if (state.pastikanPilihan() != null) state.panel = Panel.URUTAN },
        Alat("trash", "Hapus") { state.hapus() },
    )
    Row(
        Modifier
            .fillMaxWidth()
            .background(Warna.P1)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = 10.dp)
    ) {
        alat.forEach { a ->
            Column(
                Modifier
                    .width(62.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = a.aksi)
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Ik(a.ikon, 26.dp)
                Spacer(Modifier.height(6.dp))
                T(a.label, 11, FontWeight.Medium, Warna.Teks2)
            }
        }
    }
}

@Composable
private fun LembarEkspor(state: EditorState, onEkspor: () -> Unit) {
    val p = state.proyek
    val (w, h) = p.ukuranHasil()
    val bitrate = (w.toLong() * h * p.fps * 0.15).coerceIn(2_000_000.0, 60_000_000.0) + 128_000
    val mb = (bitrate * p.durasiMs / 1000.0 / 8 / 1_000_000).toInt().coerceAtLeast(1)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
            .background(Warna.P1)
            .clickable(remember { MutableInteractionSource() }, null) { }
            .padding(20.dp)
    ) {
        Box(Modifier.align(Alignment.CenterHorizontally).width(36.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Warna.P3))
        Spacer(Modifier.height(14.dp))
        T("Ekspor video", 20, FontWeight.ExtraBold)
        Spacer(Modifier.height(4.dp))
        T("${p.rasio.label} · ${w}x$h · ${formatWaktu(p.durasiMs)} · perkiraan $mb MB", 13, FontWeight.Medium, Warna.Teks2)
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            T("Resolusi", 14, FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            if (p.resolusi == 1080) T("Disarankan", 12, FontWeight.SemiBold, Warna.Aksen)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(480, 720, 1080, 1440, 2160).forEach { r ->
                Pilihan(labelResolusi(r), p.resolusi == r, Modifier.weight(1f)) { state.aturEkspor(r, p.fps) }
            }
        }
        Spacer(Modifier.height(18.dp))
        T("Frame per detik", 14, FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(24, 25, 30, 50, 60).forEach { f ->
                Pilihan("$f", p.fps == f, Modifier.weight(1f)) { state.aturEkspor(p.resolusi, f) }
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Warna.P2).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Ik("check", 20.dp, Warna.Hijau)
            Spacer(Modifier.width(10.dp))
            T("Tanpa tanda air, langsung ke galeri (Movies/BRINGAS)", 13, FontWeight.SemiBold, baris = 2)
        }
        Spacer(Modifier.height(18.dp))
        TombolUtama("Ekspor ke galeri", Modifier.fillMaxWidth(), tinggi = 52.dp, onClick = onEkspor)
    }
}

@Composable
private fun LayarProses(st: StatusEkspor, onBatal: () -> Unit, onTutup: () -> Unit, onBagikan: (Uri) -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.82f))
            .clickable(remember { MutableInteractionSource() }, null) { },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.padding(32.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Warna.P1).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (st) {
                is StatusEkspor.Jalan -> {
                    Box(contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            progress = { st.persen / 100f },
                            modifier = Modifier.size(96.dp),
                            color = Warna.Aksen,
                            trackColor = Warna.P3,
                            strokeWidth = 7.dp,
                        )
                        T("${st.persen}%", 22, FontWeight.ExtraBold)
                    }
                    Spacer(Modifier.height(18.dp))
                    T("Mengekspor video", 17, FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    T("Biarkan layar menyala sampai selesai", 13, FontWeight.Medium, Warna.Teks2)
                    Spacer(Modifier.height(20.dp))
                    Box(
                        Modifier.clip(RoundedCornerShape(20.dp)).background(Warna.P2).clickable(onClick = onBatal)
                            .padding(horizontal = 28.dp, vertical = 10.dp)
                    ) { T("Batal", 14, FontWeight.Bold) }
                }
                is StatusEkspor.Selesai -> {
                    Box(Modifier.size(72.dp).clip(CircleShape).background(Warna.Hijau.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                        Ik("check", 40.dp, Warna.Hijau)
                    }
                    Spacer(Modifier.height(16.dp))
                    T("Tersimpan di galeri", 18, FontWeight.ExtraBold)
                    Spacer(Modifier.height(4.dp))
                    T("Folder Movies/BRINGAS", 13, FontWeight.Medium, Warna.Teks2)
                    Spacer(Modifier.height(20.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            Modifier.clip(RoundedCornerShape(22.dp)).background(Warna.P2).clickable(onClick = onTutup)
                                .padding(horizontal = 24.dp, vertical = 12.dp)
                        ) { T("Selesai", 14, FontWeight.Bold) }
                        TombolUtama("Bagikan", tinggi = 44.dp, ukuranTeks = 14) { onBagikan(st.uri) }
                    }
                }
                is StatusEkspor.Gagal -> {
                    Ik("info", 44.dp, Warna.Aksen2)
                    Spacer(Modifier.height(12.dp))
                    T("Ekspor gagal", 18, FontWeight.ExtraBold)
                    Spacer(Modifier.height(6.dp))
                    T(st.pesan, 12, FontWeight.Medium, Warna.Teks2, baris = 6)
                    Spacer(Modifier.height(6.dp))
                    T("Coba resolusi lebih kecil (720p) kalau HP tidak kuat.", 12, FontWeight.Medium, Warna.Teks3, baris = 2)
                    Spacer(Modifier.height(18.dp))
                    Box(
                        Modifier.clip(RoundedCornerShape(22.dp)).background(Warna.P2).clickable(onClick = onTutup)
                            .padding(horizontal = 28.dp, vertical = 12.dp)
                    ) { T("Tutup", 14, FontWeight.Bold) }
                }
            }
        }
    }
}
