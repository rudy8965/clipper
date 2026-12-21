package id.racik.editor.ui

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import id.racik.editor.BuildConfig
import id.racik.editor.data.Gudang
import id.racik.editor.model.Proyek
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LayarBeranda(onBaru: () -> Unit, onBuka: (String) -> Unit) {
    val ctx = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    var daftar by remember { mutableStateOf<List<Proyek>?>(null) }
    var muat by remember { mutableIntStateOf(0) }
    LaunchedEffect(muat) { daftar = withContext(Dispatchers.IO) { Gudang.semua(ctx) } }
    val segera = { Toast.makeText(ctx, "Segera hadir di tahap 4", Toast.LENGTH_SHORT).show() }

    Column(Modifier.fillMaxSize().background(Warna.Latar)) {
        Box(Modifier.weight(1f)) {
            when (tab) {
                0 -> LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    item(span = { GridItemSpan(2) }) { Kepala(onBaru, segera) }
                    val isi = daftar
                    if (isi != null && isi.isEmpty()) {
                        item(span = { GridItemSpan(2) }) {
                            T("Belum ada proyek. Tekan Proyek baru untuk mulai.", 14, FontWeight.Medium, Warna.Teks3, baris = 2)
                        }
                    }
                    items(isi ?: emptyList(), key = { it.id }) { p ->
                        KartuProyek(p, onBuka = { onBuka(p.id) }, onBerubah = { muat++ })
                    }
                }
                1 -> Info(
                    "layers", "Edit massal",
                    "Hadir di tahap 4: satu resep edit (rasio, kecepatan, teks, musik, filter) diterapkan ke ratusan video sekaligus, diproses di GitHub.",
                )
                else -> Info(
                    "user", "Racik ${BuildConfig.VERSION_NAME}",
                    "Editor video tahap 1. Hasil ekspor tersimpan di galeri, folder Movies/Racik. Proyek disimpan otomatis di HP.",
                )
            }
        }
        // navigasi bawah
        Row(Modifier.fillMaxWidth().background(Warna.P1).padding(vertical = 8.dp)) {
            listOf("film" to "Proyek", "layers" to "Massal", "user" to "Saya").forEachIndexed { i, (ik, lab) ->
                val on = tab == i
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { tab = i }.padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Ik(ik, 24.dp, if (on) Warna.Teks else Warna.Teks3)
                    Spacer(Modifier.height(4.dp))
                    T(lab, 11, if (on) FontWeight.Bold else FontWeight.Medium, if (on) Warna.Teks else Warna.Teks3)
                }
            }
        }
    }
}

@Composable
private fun Kepala(onBaru: () -> Unit, segera: () -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(Warna.GradasiMiring), contentAlignment = Alignment.Center) {
                Ik("play", 16.dp, Color.White)
            }
            Spacer(Modifier.width(10.dp))
            T("Racik", 24, FontWeight.ExtraBold)
        }
        // kartu proyek baru
        Box(
            Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(24.dp)).background(Warna.GradasiMiring)
                .clickable(onClick = onBaru)
        ) {
            Box(Modifier.size(160.dp).offset(x = 230.dp, y = (-60).dp).clip(CircleShape).background(Color.White.copy(alpha = 0.09f)))
            Box(Modifier.size(112.dp).offset(x = 280.dp, y = 90.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.08f)))
            Column(Modifier.padding(20.dp)) {
                Box(Modifier.size(52.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                    Ik("plus", 26.dp, Warna.Aksen)
                }
                Spacer(Modifier.weight(1f))
                T("Proyek baru", 24, FontWeight.ExtraBold, Color.White)
                T("Ambil video dan foto dari galeri", 14, FontWeight.Medium, Color(0xFFFFE9E0))
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KartuKecil("layers", "Edit massal", "1 resep, ratusan video", Modifier.weight(1f), segera)
            KartuKecil("wand", "Resep saya", "Simpan gaya edit", Modifier.weight(1f), segera)
        }
        Spacer(Modifier.height(22.dp))
        T("Proyek terbaru", 18, FontWeight.Bold)
        Spacer(Modifier.height(2.dp))
    }
}

@Composable
private fun KartuKecil(ikon: String, judul: String, sub: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(20.dp)).background(Warna.P1).border(1.dp, Warna.P2, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick).padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(Warna.P3), contentAlignment = Alignment.Center) {
                Ik(ikon, 22.dp, Warna.Aksen)
            }
            Spacer(Modifier.weight(1f))
            Box(Modifier.clip(RoundedCornerShape(11.dp)).background(Color(0xFF2A1E1A)).padding(horizontal = 8.dp, vertical = 3.dp)) {
                T("Segera", 11, FontWeight.Bold, Warna.Aksen)
            }
        }
        Spacer(Modifier.height(12.dp))
        T(judul, 15, FontWeight.Bold)
        T(sub, 11, FontWeight.Medium, Warna.Teks2)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun KartuProyek(p: Proyek, onBuka: () -> Unit, onBerubah: () -> Unit) {
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var ganti by remember { mutableStateOf(false) }
    var hapus by remember { mutableStateOf(false) }
    Column {
        Box(
            Modifier.fillMaxWidth().height(116.dp).clip(RoundedCornerShape(16.dp)).background(Warna.P2)
                .combinedClickable(onClick = onBuka, onLongClick = { menu = true })
        ) {
            val k = p.klip.firstOrNull()
            if (k != null) {
                AsyncImage(
                    model = ImageRequest.Builder(ctx).data(Uri.parse(k.uri)).size(400).build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(
                Modifier.align(Alignment.BottomEnd).padding(8.dp).clip(RoundedCornerShape(10.dp))
                    .background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 7.dp, vertical = 2.dp)
            ) { T(formatDurasi(p.durasiMs), 11, FontWeight.Bold, Color.White) }
            Box(
                Modifier.align(Alignment.TopEnd).padding(6.dp).size(28.dp).clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.4f)).clickable { menu = true },
                contentAlignment = Alignment.Center,
            ) { Ik("dots", 18.dp, Color.White) }
            DropdownMenu(menu, onDismissRequest = { menu = false }, modifier = Modifier.background(Warna.P2)) {
                DropdownMenuItem(text = { T("Ganti nama", 14) }, onClick = { menu = false; ganti = true })
                DropdownMenuItem(text = { T("Hapus", 14, warna = Warna.Aksen2) }, onClick = { menu = false; hapus = true })
            }
        }
        Spacer(Modifier.height(8.dp))
        T(p.nama, 14, FontWeight.Bold)
        val tgl = SimpleDateFormat("d MMM", Locale("id", "ID")).format(Date(p.diubah))
        T("$tgl · ${p.rasio.label} · ${p.klip.size} klip", 11, FontWeight.Medium, Warna.Teks2)
    }

    if (ganti) {
        var nama by remember { mutableStateOf(p.nama) }
        AlertDialog(
            onDismissRequest = { ganti = false },
            containerColor = Warna.P1,
            title = { T("Ganti nama", 18, FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = nama, onValueChange = { nama = it }, singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Warna.Aksen, unfocusedBorderColor = Warna.P3,
                        focusedTextColor = Warna.Teks, unfocusedTextColor = Warna.Teks, cursorColor = Warna.Aksen,
                    ),
                )
            },
            confirmButton = {
                Box(Modifier.clip(RoundedCornerShape(16.dp)).clickable {
                    if (nama.isNotBlank()) Gudang.simpan(ctx, p.copy(nama = nama.trim(), diubah = System.currentTimeMillis()))
                    ganti = false; onBerubah()
                }.padding(12.dp)) { T("Simpan", 14, FontWeight.Bold, Warna.Aksen) }
            },
            dismissButton = {
                Box(Modifier.clip(RoundedCornerShape(16.dp)).clickable { ganti = false }.padding(12.dp)) { T("Batal", 14, FontWeight.Bold, Warna.Teks2) }
            },
        )
    }
    if (hapus) {
        AlertDialog(
            onDismissRequest = { hapus = false },
            containerColor = Warna.P1,
            title = { T("Hapus proyek?", 18, FontWeight.Bold) },
            text = { T("\"${p.nama}\" akan dihapus dari Racik. Video asli di galeri tidak ikut terhapus.", 14, FontWeight.Medium, Warna.Teks2, baris = 4) },
            confirmButton = {
                Box(Modifier.clip(RoundedCornerShape(16.dp)).clickable {
                    Gudang.hapus(ctx, p.id); hapus = false; onBerubah()
                }.padding(12.dp)) { T("Hapus", 14, FontWeight.Bold, Warna.Aksen2) }
            },
            dismissButton = {
                Box(Modifier.clip(RoundedCornerShape(16.dp)).clickable { hapus = false }.padding(12.dp)) { T("Batal", 14, FontWeight.Bold, Warna.Teks2) }
            },
        )
    }
}

@Composable
private fun Info(ikon: String, judul: String, isi: String) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(20.dp)).background(Warna.P2), contentAlignment = Alignment.Center) {
            Ik(ikon, 32.dp, Warna.Aksen)
        }
        Spacer(Modifier.height(16.dp))
        T(judul, 20, FontWeight.ExtraBold)
        Spacer(Modifier.height(8.dp))
        T(isi, 14, FontWeight.Medium, Warna.Teks2, rata = androidx.compose.ui.text.style.TextAlign.Center, baris = 6)
    }
}
