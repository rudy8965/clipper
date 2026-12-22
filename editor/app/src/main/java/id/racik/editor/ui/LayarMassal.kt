package id.racik.editor.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import id.racik.editor.data.Gudang
import id.racik.editor.editor.formatKecepatan
import id.racik.editor.editor.kecepatanKePos
import id.racik.editor.editor.posKeKecepatan
import id.racik.editor.media.KeadaanMassal
import id.racik.editor.media.PemrosesMassal
import id.racik.editor.media.StatusTugas
import id.racik.editor.model.Isi
import id.racik.editor.model.Klip
import id.racik.editor.model.Posisi
import id.racik.editor.model.Rasio
import id.racik.editor.model.Resep
import id.racik.editor.model.Sudut
import kotlin.math.roundToInt

/** Alur edit massal: pilih video → resep → proses. */
@Composable
fun AlurMassal(resepAwal: Resep?, onKeluar: () -> Unit) {
    val keadaan by PemrosesMassal.keadaan.collectAsState()
    var sumber by remember { mutableStateOf<List<Klip>>(emptyList()) }
    var resep by remember { mutableStateOf(resepAwal ?: Resep()) }

    val k = keadaan
    when {
        k != null -> LayarProsesMassal(k, onKeluar)
        sumber.isEmpty() -> LayarGaleri(
            onTutup = onKeluar,
            onSelesai = { sumber = it },
            judul = "Edit massal",
            labelTombol = "Lanjut",
            hanyaVideo = true,
        )
        else -> LayarResep(
            resep = resep,
            sumber = sumber,
            onUbah = { resep = it },
            onKembali = { sumber = emptyList() },
        )
    }
}

private enum class Lembar { RASIO, POTONG, KECEPATAN, SUARA, TEKS, LOGO, AKHIRAN, HASIL }

@Composable
private fun LayarResep(resep: Resep, sumber: List<Klip>, onUbah: (Resep) -> Unit, onKembali: () -> Unit) {
    val ctx = LocalContext.current
    var lembar by remember { mutableStateOf<Lembar?>(null) }
    var contoh by remember { mutableIntStateOf(0) }
    var simpan by remember { mutableStateOf(false) }
    val jumlah = remember(resep, sumber) { PemrosesMassal.hitungTugas(resep, sumber).size }

    val izinNotif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        PemrosesMassal.mulai(ctx, resep, sumber)
    }

    BackHandler { if (lembar != null) lembar = null else onKembali() }

    Box(Modifier.fillMaxSize().background(Warna.Latar)) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).clip(CircleShape).clickable { onKembali() }, contentAlignment = Alignment.Center) { Ik("back", 26.dp) }
                T(resep.nama, 17, FontWeight.Bold, modifier = Modifier.weight(1f), rata = TextAlign.Center)
                Box(Modifier.clip(RoundedCornerShape(10.dp)).clickable { simpan = true }.padding(8.dp)) {
                    T("Simpan", 14, FontWeight.Bold, Warna.Aksen)
                }
            }
            // pratinjau satu video dengan resep
            Box(Modifier.fillMaxWidth().height(250.dp).background(Color(0xFF060608)), contentAlignment = Alignment.Center) {
                val k = sumber[contoh.coerceIn(0, sumber.lastIndex)]
                PratinjauResep(resep, k, Modifier.padding(vertical = 10.dp))
                Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                    T("Contoh: video ${contoh + 1} dari ${sumber.size}", 11, FontWeight.SemiBold, Warna.Teks3)
                    Spacer(Modifier.weight(1f))
                    if (sumber.size > 1) {
                        T("Lihat lain", 11, FontWeight.Bold, Warna.Aksen, Modifier.clickable { contoh = (contoh + 1) % sumber.size })
                    }
                }
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BarisResep("ratio", "Rasio", "${resep.rasio.label} · ${resep.isi.label.lowercase()}") { lembar = Lembar.RASIO }
                BarisResep("split", "Potong", ringkasPotong(resep)) { lembar = Lembar.POTONG }
                BarisResep("speed", "Kecepatan", formatKecepatan(resep.kecepatan)) { lembar = Lembar.KECEPATAN }
                BarisResep("vol", "Suara", ringkasSuara(resep)) { lembar = Lembar.SUARA }
                BarisResep("edit", "Teks", if (!resep.teksAktif) "tidak ada" else if (resep.teksNamaBerkas) "nama berkas · ${resep.posisiTeks.label.lowercase()}" else "\"${resep.teks.take(16)}\" · ${resep.posisiTeks.label.lowercase()}") { lembar = Lembar.TEKS }
                BarisResep("photo", "Logo", if (resep.logoUri == null) "tidak ada" else (if (resep.logoVideo) "video · " else "") + resep.sudutLogo.label.lowercase()) { lembar = Lembar.LOGO }
                BarisResep("right", "Akhiran", resep.akhiranNama ?: "tidak ada") { lembar = Lembar.AKHIRAN }
                BarisResep("film", "Hasil", "${if (resep.resolusi == 1440) "2K" else if (resep.resolusi == 2160) "4K" else "${resep.resolusi}p"} · ${resep.fps} fps") { lembar = Lembar.HASIL }
            }
            Column(Modifier.fillMaxWidth().background(Warna.P1).padding(16.dp)) {
                if (jumlah != sumber.size) {
                    T("${sumber.size} video sumber jadi $jumlah video hasil", 12, FontWeight.Medium, Warna.Teks2)
                    Spacer(Modifier.height(8.dp))
                }
                TombolUtama("Proses $jumlah video", Modifier.fillMaxWidth(), tinggi = 50.dp, aktif = jumlah > 0) {
                    Gudang.simpanResep(ctx, resep)
                    if (Build.VERSION.SDK_INT >= 33) izinNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else PemrosesMassal.mulai(ctx, resep, sumber)
                }
            }
        }

        lembar?.let { l ->
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f))
                    .clickable(remember { MutableInteractionSource() }, null) { lembar = null }
            )
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).background(Warna.P1)
                    .clickable(remember { MutableInteractionSource() }, null) { }
                    .padding(horizontal = 20.dp).padding(top = 10.dp, bottom = 20.dp)
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).width(36.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Warna.P3))
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    T(judulLembar(l), 18, FontWeight.ExtraBold)
                    Spacer(Modifier.weight(1f))
                    Box(
                        Modifier.size(width = 46.dp, height = 32.dp).clip(RoundedCornerShape(16.dp)).background(Warna.Aksen)
                            .clickable { lembar = null },
                        contentAlignment = Alignment.Center,
                    ) { Ik("check", 22.dp, Color.White) }
                }
                Spacer(Modifier.height(14.dp))
                when (l) {
                    Lembar.RASIO -> IsiRasio(resep, onUbah)
                    Lembar.POTONG -> IsiPotong(resep, sumber.size, onUbah)
                    Lembar.KECEPATAN -> IsiKecepatan(resep, onUbah)
                    Lembar.SUARA -> IsiSuara(resep, onUbah)
                    Lembar.TEKS -> IsiTeks(resep, onUbah)
                    Lembar.LOGO -> IsiLogo(resep, onUbah)
                    Lembar.AKHIRAN -> IsiAkhiran(resep, onUbah)
                    Lembar.HASIL -> IsiHasil(resep, onUbah)
                }
            }
        }
    }

    if (simpan) {
        var nama by remember { mutableStateOf(if (resep.nama == "Resep baru") "" else resep.nama) }
        AlertDialog(
            onDismissRequest = { simpan = false },
            containerColor = Warna.P1,
            title = { T("Simpan resep", 18, FontWeight.Bold) },
            text = { KolomTeks(nama, "Nama resep") { nama = it } },
            confirmButton = {
                Box(Modifier.clip(RoundedCornerShape(16.dp)).clickable {
                    val baru = resep.copy(nama = nama.trim().ifBlank { "Resep tanpa nama" })
                    onUbah(baru)
                    Gudang.simpanResep(ctx, baru)
                    Toast.makeText(ctx, "Resep disimpan", Toast.LENGTH_SHORT).show()
                    simpan = false
                }.padding(12.dp)) { T("Simpan", 14, FontWeight.Bold, Warna.Aksen) }
            },
            dismissButton = {
                Box(Modifier.clip(RoundedCornerShape(16.dp)).clickable { simpan = false }.padding(12.dp)) { T("Batal", 14, FontWeight.Bold, Warna.Teks2) }
            },
        )
    }
}

private fun judulLembar(l: Lembar) = when (l) {
    Lembar.RASIO -> "Rasio"
    Lembar.POTONG -> "Potong"
    Lembar.KECEPATAN -> "Kecepatan"
    Lembar.SUARA -> "Suara"
    Lembar.TEKS -> "Teks"
    Lembar.LOGO -> "Logo"
    Lembar.AKHIRAN -> "Akhiran video"
    Lembar.HASIL -> "Hasil"
}

private fun detik(ms: Long): String {
    val d = ms / 1000f
    return if (d == d.toInt().toFloat()) "${d.toInt()} dtk" else "%.1f dtk".format(d)
}

private fun ringkasPotong(r: Resep): String {
    val bagian = ArrayList<String>()
    if (r.buangAwalMs > 0) bagian += "awal ${detik(r.buangAwalMs)}"
    if (r.buangAkhirMs > 0) bagian += "akhir ${detik(r.buangAkhirMs)}"
    if (r.maksMs > 0) bagian += "maks ${detik(r.maksMs)}" + if (r.bagi) " (dibagi)" else ""
    return if (bagian.isEmpty()) "utuh" else bagian.joinToString(" · ")
}

private fun ringkasSuara(r: Resep): String {
    val asli = if (r.volumeAsli <= 0.001f) "asli bisu" else "asli ${(r.volumeAsli * 100).roundToInt()}%"
    return if (r.musikUri != null) "$asli + musik" else asli
}

@Composable
private fun BarisResep(ikon: String, judul: String, nilai: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Warna.P1)
            .border(1.dp, Warna.P2, RoundedCornerShape(16.dp)).clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(Warna.P3), contentAlignment = Alignment.Center) {
            Ik(ikon, 22.dp, Warna.Aksen)
        }
        Spacer(Modifier.width(12.dp))
        T(judul, 15, FontWeight.Bold)
        Spacer(Modifier.width(10.dp))
        T(nilai, 13, FontWeight.SemiBold, Warna.Teks2, Modifier.weight(1f), rata = TextAlign.End)
        Spacer(Modifier.width(4.dp))
        Ik("right", 18.dp, Warna.Teks3)
    }
}

@Composable
private fun PratinjauResep(r: Resep, k: Klip, modifier: Modifier) {
    val ctx = LocalContext.current
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val rasio = if (r.rasio == Rasio.ASLI) k.rasio else r.rasio.w.toFloat() / r.rasio.h
        val maksH = maxHeight - 20.dp
        val maksW = maxWidth - 40.dp
        val (w, h) = if (maksW / maksH > rasio) (maksH * rasio) to maksH else maksW to (maksW / rasio)
        val req = remember(k.uri, r.buangAwalMs) {
            ImageRequest.Builder(ctx).data(Uri.parse(k.uri)).videoFrameMillis(r.buangAwalMs.coerceAtMost(k.durasiAsliMs)).size(540).build()
        }
        Box(Modifier.size(w, h).clip(RoundedCornerShape(6.dp)).clipToBounds().background(Color.Black)) {
            if (r.isi == Isi.BURAM) {
                AsyncImage(req, null, Modifier.fillMaxSize().blur(18.dp), contentScale = ContentScale.FillBounds)
            }
            AsyncImage(
                req, null, Modifier.fillMaxSize(),
                contentScale = if (r.isi == Isi.PENUHI) ContentScale.Crop else ContentScale.Fit,
            )
            if (r.teksAktif) {
                val teks = if (r.teksNamaBerkas) k.nama else r.teks
                if (teks.isNotBlank()) {
                    val ukuran = (w.value * listOf(0.045f, 0.06f, 0.08f)[r.ukuranTeks.coerceIn(0, 2)])
                    val pos = when (r.posisiTeks) {
                        Posisi.ATAS -> Alignment.TopCenter
                        Posisi.TENGAH -> Alignment.Center
                        Posisi.BAWAH -> Alignment.BottomCenter
                    }
                    val geser = when (r.posisiTeks) {
                        Posisi.ATAS -> Modifier.padding(top = h * 0.1f)
                        Posisi.TENGAH -> Modifier
                        Posisi.BAWAH -> Modifier.padding(bottom = h * 0.16f)
                    }
                    Box(
                        Modifier.align(pos).then(geser).padding(horizontal = w * 0.08f)
                            .clip(RoundedCornerShape((ukuran * 0.35f).dp)).background(Color.Black.copy(alpha = 0.59f))
                            .padding(horizontal = (ukuran * 0.45f).dp, vertical = (ukuran * 0.3f).dp)
                    ) {
                        androidx.compose.material3.Text(
                            teks, color = Color.White, fontFamily = Inter, fontWeight = FontWeight.ExtraBold,
                            fontSize = ukuran.sp, lineHeight = (ukuran * 1.2f).sp, textAlign = TextAlign.Center, maxLines = 3,
                        )
                    }
                }
            }
            r.logoUri?.let { lu ->
                val lebar = w * listOf(0.12f, 0.18f, 0.26f)[r.ukuranLogo.coerceIn(0, 2)]
                val pos = when (r.sudutLogo) {
                    Sudut.KIRI_ATAS -> Alignment.TopStart
                    Sudut.KANAN_ATAS -> Alignment.TopEnd
                    Sudut.KIRI_BAWAH -> Alignment.BottomStart
                    Sudut.KANAN_BAWAH -> Alignment.BottomEnd
                }
                AsyncImage(
                    Uri.parse(lu), null,
                    Modifier.align(pos).padding(horizontal = w * 0.045f, vertical = h * 0.06f).width(lebar),
                    contentScale = ContentScale.FillWidth,
                )
            }
        }
    }
}

// ---------------- isi lembar ----------------

@Composable
private fun warnaGeser() = SliderDefaults.colors(
    thumbColor = Color.White, activeTrackColor = Warna.Aksen, inactiveTrackColor = Warna.P3,
    activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent,
)

@Composable
private fun warnaSakelar() = SwitchDefaults.colors(
    checkedThumbColor = Color.White, checkedTrackColor = Warna.Aksen, checkedBorderColor = Warna.Aksen,
    uncheckedThumbColor = Warna.Teks2, uncheckedTrackColor = Warna.P3, uncheckedBorderColor = Warna.P3,
)

@Composable
private fun Label(judul: String, nilai: String? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        T(judul, 14, FontWeight.Bold)
        Spacer(Modifier.weight(1f))
        if (nilai != null) T(nilai, 14, FontWeight.ExtraBold, Warna.Aksen)
    }
}

@Composable
private fun Chip(label: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(18.dp)).background(if (on) Warna.Aksen else Warna.P2)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) { T(label, 12, FontWeight.Bold, if (on) Color.White else Warna.Teks2) }
}

@Composable
private fun BarisChip(isi: @Composable () -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { isi() }
}

@Composable
private fun KolomTeks(nilai: String, petunjuk: String, onUbah: (String) -> Unit) {
    OutlinedTextField(
        value = nilai, onValueChange = onUbah, modifier = Modifier.fillMaxWidth(),
        placeholder = { T(petunjuk, 14, warna = Warna.Teks3) },
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Warna.Aksen, unfocusedBorderColor = Warna.P3,
            focusedTextColor = Warna.Teks, unfocusedTextColor = Warna.Teks, cursorColor = Warna.Aksen,
        ),
    )
}

@Composable
private fun ColumnScope.IsiRasio(r: Resep, onUbah: (Resep) -> Unit) {
    BarisChip { Rasio.entries.forEach { x -> Chip(x.label, r.rasio == x) { onUbah(r.copy(rasio = x)) } } }
    Spacer(Modifier.height(6.dp))
    T(r.rasio.keterangan, 12, FontWeight.Medium, Warna.Teks3)
    Spacer(Modifier.height(14.dp))
    Label("Isi layar")
    Spacer(Modifier.height(8.dp))
    BarisChip { Isi.entries.forEach { x -> Chip(x.label, r.isi == x) { onUbah(r.copy(isi = x)) } } }
}

@Composable
private fun ColumnScope.IsiPotong(r: Resep, jumlahVideo: Int, onUbah: (Resep) -> Unit) {
    Label("Buang di awal", detik(r.buangAwalMs))
    Slider(r.buangAwalMs / 1000f, { onUbah(r.copy(buangAwalMs = ((it * 2).roundToInt() * 500L))) }, valueRange = 0f..30f, colors = warnaGeser())
    Label("Buang di akhir", detik(r.buangAkhirMs))
    Slider(r.buangAkhirMs / 1000f, { onUbah(r.copy(buangAkhirMs = ((it * 2).roundToInt() * 500L))) }, valueRange = 0f..30f, colors = warnaGeser())
    Label("Durasi maksimal", if (r.maksMs <= 0) "tanpa batas" else detik(r.maksMs))
    Slider(r.maksMs / 1000f, { onUbah(r.copy(maksMs = it.roundToInt() * 1000L)) }, valueRange = 0f..180f, colors = warnaGeser())
    if (r.maksMs > 0) {
        Spacer(Modifier.height(4.dp))
        T("Kalau masih lebih panjang", 13, FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Ambil awal", !r.bagi, Modifier.weight(1f)) { onUbah(r.copy(bagi = false)) }
            Chip("Bagi jadi beberapa", r.bagi, Modifier.weight(1f)) { onUbah(r.copy(bagi = true)) }
        }
    }
    Spacer(Modifier.height(10.dp))
    T("Berlaku sama untuk semua $jumlahVideo video.", 12, FontWeight.Medium, Warna.Teks3)
}

@Composable
private fun ColumnScope.IsiKecepatan(r: Resep, onUbah: (Resep) -> Unit) {
    Label("Kecepatan", formatKecepatan(r.kecepatan))
    Slider(kecepatanKePos(r.kecepatan), { onUbah(r.copy(kecepatan = posKeKecepatan(it))) }, colors = warnaGeser())
    Spacer(Modifier.height(4.dp))
    BarisChip { listOf(0.5f, 1f, 1.2f, 1.5f, 2f, 3f).forEach { s -> Chip(formatKecepatan(s), r.kecepatan == s) { onUbah(r.copy(kecepatan = s)) } } }
    Spacer(Modifier.height(12.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        T("Jaga nada suara", 14, FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Switch(r.jagaNada, { onUbah(r.copy(jagaNada = it)) }, colors = warnaSakelar())
    }
}

@Composable
private fun ColumnScope.IsiSuara(r: Resep, onUbah: (Resep) -> Unit) {
    val ctx = LocalContext.current
    val pilihMusik = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            onUbah(r.copy(musikUri = uri.toString(), musikNama = id.racik.editor.data.Galeri.namaBerkas(ctx, uri)))
        }
    }
    Label("Suara asli", if (r.volumeAsli <= 0.001f) "bisu" else "${(r.volumeAsli * 100).roundToInt()}%")
    Slider(r.volumeAsli, { onUbah(r.copy(volumeAsli = (it * 20).roundToInt() / 20f)) }, valueRange = 0f..2f, colors = warnaGeser())
    Spacer(Modifier.height(10.dp))
    Label("Musik latar")
    Spacer(Modifier.height(8.dp))
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Warna.P2).clickable { pilihMusik.launch(arrayOf("audio/*")) }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Ik("vol", 20.dp, Warna.Biru)
        Spacer(Modifier.width(10.dp))
        T(r.musikNama ?: "Pilih musik dari HP", 14, FontWeight.SemiBold, if (r.musikUri != null) Warna.Teks else Warna.Teks2, Modifier.weight(1f))
        if (r.musikUri != null) {
            Box(Modifier.size(28.dp).clip(CircleShape).clickable { onUbah(r.copy(musikUri = null, musikNama = null)) }, contentAlignment = Alignment.Center) {
                Ik("x", 16.dp, Warna.Teks2)
            }
        }
    }
    if (r.musikUri != null) {
        Spacer(Modifier.height(10.dp))
        Label("Volume musik", "${(r.volumeMusik * 100).roundToInt()}%")
        Slider(r.volumeMusik, { onUbah(r.copy(volumeMusik = (it * 20).roundToInt() / 20f)) }, valueRange = 0f..1f, colors = warnaGeser())
        T("Musik diulang dari awal kalau videonya lebih panjang.", 12, FontWeight.Medium, Warna.Teks3)
    }
}

@Composable
private fun ColumnScope.IsiTeks(r: Resep, onUbah: (Resep) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        T("Tampilkan teks", 14, FontWeight.Bold, modifier = Modifier.weight(1f))
        Switch(r.teksAktif, { onUbah(r.copy(teksAktif = it)) }, colors = warnaSakelar())
    }
    if (!r.teksAktif) return
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip("Teks sendiri", !r.teksNamaBerkas, Modifier.weight(1f)) { onUbah(r.copy(teksNamaBerkas = false)) }
        Chip("Nama berkas", r.teksNamaBerkas, Modifier.weight(1f)) { onUbah(r.copy(teksNamaBerkas = true)) }
    }
    if (!r.teksNamaBerkas) {
        Spacer(Modifier.height(10.dp))
        KolomTeks(r.teks, "Tulis judul") { onUbah(r.copy(teks = it)) }
    }
    Spacer(Modifier.height(12.dp))
    Label("Posisi")
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Posisi.entries.forEach { p -> Chip(p.label, r.posisiTeks == p, Modifier.weight(1f)) { onUbah(r.copy(posisiTeks = p)) } }
    }
    Spacer(Modifier.height(12.dp))
    Label("Ukuran")
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Kecil", "Sedang", "Besar").forEachIndexed { i, s -> Chip(s, r.ukuranTeks == i, Modifier.weight(1f)) { onUbah(r.copy(ukuranTeks = i)) } }
    }
}

@Composable
private fun ColumnScope.IsiLogo(r: Resep, onUbah: (Resep) -> Unit) {
    val ctx = LocalContext.current
    val pilih = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val video = ctx.contentResolver.getType(uri)?.startsWith("video/") == true
            onUbah(r.copy(logoUri = uri.toString(), logoVideo = video))
        }
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Warna.P2)
            .clickable { pilih.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (r.logoUri != null) {
            AsyncImage(Uri.parse(r.logoUri), null, Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Fit)
        } else Ik("photo", 24.dp, Warna.Teks2)
        Spacer(Modifier.width(12.dp))
        T(if (r.logoUri != null) (if (r.logoVideo) "Ganti logo (video)" else "Ganti logo") else "Pilih logo: gambar atau video", 14, FontWeight.SemiBold, modifier = Modifier.weight(1f))
        if (r.logoUri != null) {
            Box(Modifier.size(28.dp).clip(CircleShape).clickable { onUbah(r.copy(logoUri = null, logoVideo = false)) }, contentAlignment = Alignment.Center) {
                Ik("x", 16.dp, Warna.Teks2)
            }
        }
    }
    if (r.logoUri == null) {
        Spacer(Modifier.height(8.dp))
        T("Logo PNG dengan latar transparan hasilnya paling rapi. Logo video diputar berulang (6 detik pertama).", 12, FontWeight.Medium, Warna.Teks3, baris = 3)
        return
    }
    Spacer(Modifier.height(12.dp))
    Label("Posisi")
    Spacer(Modifier.height(8.dp))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Sudut.entries.chunked(2).forEach { baris ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                baris.forEach { s -> Chip(s.label, r.sudutLogo == s, Modifier.weight(1f)) { onUbah(r.copy(sudutLogo = s)) } }
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    Label("Ukuran")
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Kecil", "Sedang", "Besar").forEachIndexed { i, s -> Chip(s, r.ukuranLogo == i, Modifier.weight(1f)) { onUbah(r.copy(ukuranLogo = i)) } }
    }
}

@Composable
private fun ColumnScope.IsiAkhiran(r: Resep, onUbah: (Resep) -> Unit) {
    val ctx = LocalContext.current
    val pilih = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            onUbah(r.copy(akhiranUri = uri.toString(), akhiranNama = id.racik.editor.data.Galeri.namaBerkas(ctx, uri)))
        }
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Warna.P2)
            .clickable { pilih.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (r.akhiranUri != null) {
            AsyncImage(
                ImageRequest.Builder(ctx).data(Uri.parse(r.akhiranUri)).size(160).build(), null,
                Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop,
            )
        } else Ik("film", 24.dp, Warna.Teks2)
        Spacer(Modifier.width(12.dp))
        T(r.akhiranNama ?: "Pilih video penutup", 14, FontWeight.SemiBold, modifier = Modifier.weight(1f))
        if (r.akhiranUri != null) {
            Box(Modifier.size(28.dp).clip(CircleShape).clickable { onUbah(r.copy(akhiranUri = null, akhiranNama = null)) }, contentAlignment = Alignment.Center) {
                Ik("x", 16.dp, Warna.Teks2)
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    T("Video ini ditempel utuh di akhir setiap video hasil, dengan rasio dan isi layar yang sama.", 12, FontWeight.Medium, Warna.Teks3, baris = 3)
}

@Composable
private fun ColumnScope.IsiHasil(r: Resep, onUbah: (Resep) -> Unit) {
    Label("Resolusi")
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(480 to "480p", 720 to "720p", 1080 to "1080p", 1440 to "2K", 2160 to "4K").forEach { (v, s) ->
            Pilihan(s, r.resolusi == v, Modifier.weight(1f)) { onUbah(r.copy(resolusi = v)) }
        }
    }
    Spacer(Modifier.height(14.dp))
    Label("Frame per detik")
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(24, 25, 30, 50, 60).forEach { f -> Pilihan("$f", r.fps == f, Modifier.weight(1f)) { onUbah(r.copy(fps = f)) } }
    }
    Spacer(Modifier.height(10.dp))
    T("Untuk ratusan video, 720p atau 1080p paling cepat.", 12, FontWeight.Medium, Warna.Teks3)
}

// ---------------- proses ----------------

@Composable
private fun LayarProsesMassal(k: KeadaanMassal, onKeluar: () -> Unit) {
    val ctx = LocalContext.current
    var tanyaBatal by remember { mutableStateOf(false) }
    BackHandler { onKeluar() }
    val total = k.tugas.size
    val n = k.selesai + k.gagal
    Column(Modifier.fillMaxSize().background(Warna.Latar)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).clickable { onKeluar() }, contentAlignment = Alignment.Center) { Ik("back", 26.dp) }
            T(
                when {
                    k.dibatalkan -> "Dibatalkan"
                    k.tuntas -> "Selesai"
                    k.dijeda -> "Dijeda"
                    else -> "Memproses"
                }, 17, FontWeight.Bold, modifier = Modifier.weight(1f), rata = TextAlign.Center,
            )
            Spacer(Modifier.width(40.dp))
        }
        Box(Modifier.fillMaxWidth().padding(top = 12.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                progress = { if (total == 0) 0f else n / total.toFloat() },
                modifier = Modifier.size(150.dp),
                color = Warna.Aksen, trackColor = Warna.P3, strokeWidth = 12.dp,
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                T("$n/$total", 28, FontWeight.ExtraBold)
                T("video selesai", 12, FontWeight.SemiBold, Warna.Teks2)
            }
        }
        Spacer(Modifier.height(14.dp))
        val keterangan = when {
            k.tuntas && !k.dibatalkan -> "${k.selesai} video tersimpan di Movies/${k.folder}"
            k.dibatalkan -> "${k.selesai} video sudah tersimpan sebelum dibatalkan"
            k.dijeda -> "Dijeda setelah video yang sedang diproses"
            k.rataMs > 0 -> "Sisa kira-kira ${(k.rataMs * k.sisa / 60000).toInt() + 1} menit"
            else -> "Menghitung sisa waktu"
        }
        T(keterangan, 15, FontWeight.Bold, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp), rata = TextAlign.Center, baris = 2)
        if (!k.tuntas) {
            T("Boleh keluar dari aplikasi, proses jalan terus", 12, FontWeight.Medium, Warna.Teks2,
                Modifier.fillMaxWidth().padding(top = 4.dp), rata = TextAlign.Center)
        }
        if (k.gagal > 0) {
            T("${k.gagal} video gagal", 12, FontWeight.Bold, Warna.Aksen2, Modifier.fillMaxWidth().padding(top = 4.dp), rata = TextAlign.Center)
        }
        Spacer(Modifier.height(12.dp))
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(k.tugas, key = { it.nomor }) { t ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Warna.P1).padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AsyncImage(
                        ImageRequest.Builder(ctx).data(Uri.parse(t.sumber.uri)).videoFrameMillis(t.mulaiMs).size(120).build(),
                        null, Modifier.size(42.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        T(t.judul, 13, FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        when (t.status) {
                            StatusTugas.JALAN -> LinearProgressIndicator(
                                progress = { t.persen / 100f },
                                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                                color = Warna.Aksen, trackColor = Warna.P3,
                            )
                            StatusTugas.SELESAI -> T(t.pesan ?: "Tersimpan di galeri", 11, FontWeight.Medium, if (t.pesan != null) Warna.Aksen else Warna.Teks2, baris = 2)
                            StatusTugas.GAGAL -> T(t.pesan ?: "Gagal", 11, FontWeight.Medium, Warna.Aksen2, baris = 4)
                            StatusTugas.ANTRE -> T("Menunggu giliran", 11, FontWeight.Medium, Warna.Teks3)
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    when (t.status) {
                        StatusTugas.JALAN -> T("${t.persen}%", 12, FontWeight.ExtraBold, Warna.Aksen)
                        StatusTugas.SELESAI -> Box(Modifier.size(24.dp).clip(CircleShape).background(Warna.Hijau.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                            Ik("check", 16.dp, Warna.Hijau)
                        }
                        StatusTugas.GAGAL -> Ik("info", 20.dp, Warna.Aksen2)
                        StatusTugas.ANTRE -> Unit
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (k.tuntas) {
                if (k.gagal > 0 && !k.berjalan) {
                    Box(
                        Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).background(Warna.P2)
                            .clickable { PemrosesMassal.ulangiGagal(ctx) }.padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) { T("Ulangi yang gagal", 15, FontWeight.Bold) }
                }
                TombolUtama("Selesai", Modifier.weight(1f), tinggi = 48.dp) {
                    PemrosesMassal.bersihkan()
                    onKeluar()
                }
            } else {
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).background(Warna.P2)
                        .clickable { if (k.dijeda) PemrosesMassal.lanjut(ctx) else PemrosesMassal.jeda() }
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center,
                ) { T(if (k.dijeda) "Lanjutkan" else "Jeda", 15, FontWeight.Bold) }
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).background(Warna.P2)
                        .clickable { tanyaBatal = true }.padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center,
                ) { T("Batalkan", 15, FontWeight.Bold, Color(0xFFFF5C7A)) }
            }
        }
    }
    if (tanyaBatal) {
        AlertDialog(
            onDismissRequest = { tanyaBatal = false },
            containerColor = Warna.P1,
            title = { T("Batalkan edit massal?", 18, FontWeight.Bold) },
            text = { T("Video yang sudah jadi tetap tersimpan di galeri. Sisanya tidak diproses.", 14, FontWeight.Medium, Warna.Teks2, baris = 3) },
            confirmButton = {
                Box(Modifier.clip(RoundedCornerShape(16.dp)).clickable { PemrosesMassal.batal(); tanyaBatal = false }.padding(12.dp)) {
                    T("Batalkan", 14, FontWeight.Bold, Warna.Aksen2)
                }
            },
            dismissButton = {
                Box(Modifier.clip(RoundedCornerShape(16.dp)).clickable { tanyaBatal = false }.padding(12.dp)) { T("Lanjut proses", 14, FontWeight.Bold, Warna.Teks2) }
            },
        )
    }
}

/** Daftar resep tersimpan (tab Massal di beranda). */
@Composable
fun DaftarResep(onMulai: (String?) -> Unit) {
    val ctx = LocalContext.current
    var muat by remember { mutableIntStateOf(0) }
    val daftar = remember(muat) { Gudang.semuaResep(ctx) }
    val keadaan by PemrosesMassal.keadaan.collectAsState()
    var hapus by remember { mutableStateOf<Resep?>(null) }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(18.dp))
        T("Edit massal", 24, FontWeight.ExtraBold)
        Spacer(Modifier.height(4.dp))
        T("Satu resep diterapkan ke banyak video sekaligus, diproses di HP.", 13, FontWeight.Medium, Warna.Teks2, baris = 2)
        Spacer(Modifier.height(16.dp))
        val k = keadaan
        if (k != null) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Warna.P1).clickable { onMulai(null) }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    T(if (k.tuntas) "Edit massal selesai" else "Sedang memproses", 15, FontWeight.Bold)
                    T("${k.selesai + k.gagal} dari ${k.tugas.size} video", 12, FontWeight.Medium, Warna.Teks2)
                }
                Ik("right", 20.dp, Warna.Teks2)
            }
        } else {
            TombolUtama("Mulai edit massal", Modifier.fillMaxWidth(), tinggi = 52.dp) { onMulai(null) }
        }
        Spacer(Modifier.height(22.dp))
        T("Resep saya", 18, FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        if (daftar.isEmpty()) {
            T("Belum ada resep. Resep tersimpan otomatis saat kamu memproses video.", 13, FontWeight.Medium, Warna.Teks3, baris = 3)
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
            items(daftar, key = { it.id }) { r ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Warna.P1)
                        .clickable(enabled = k == null) { onMulai(r.id) }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(Warna.P3), contentAlignment = Alignment.Center) {
                        Ik("wand", 20.dp, Warna.Aksen)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        T(r.nama, 15, FontWeight.Bold)
                        T("${r.rasio.label} · ${ringkasPotong(r)} · ${formatKecepatan(r.kecepatan)}", 11, FontWeight.Medium, Warna.Teks2)
                    }
                    Box(Modifier.size(32.dp).clip(CircleShape).clickable { hapus = r }, contentAlignment = Alignment.Center) {
                        Ik("trash", 18.dp, Warna.Teks3)
                    }
                }
            }
        }
    }
    hapus?.let { r ->
        AlertDialog(
            onDismissRequest = { hapus = null },
            containerColor = Warna.P1,
            title = { T("Hapus resep?", 18, FontWeight.Bold) },
            text = { T("\"${r.nama}\" akan dihapus. Video yang sudah jadi tidak ikut terhapus.", 14, FontWeight.Medium, Warna.Teks2, baris = 3) },
            confirmButton = {
                Box(Modifier.clip(RoundedCornerShape(16.dp)).clickable { Gudang.hapusResep(ctx, r.id); hapus = null; muat++ }.padding(12.dp)) {
                    T("Hapus", 14, FontWeight.Bold, Warna.Aksen2)
                }
            },
            dismissButton = {
                Box(Modifier.clip(RoundedCornerShape(16.dp)).clickable { hapus = null }.padding(12.dp)) { T("Batal", 14, FontWeight.Bold, Warna.Teks2) }
            },
        )
    }
}
