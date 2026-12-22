package id.racik.editor.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import id.racik.editor.data.Galeri
import id.racik.editor.data.Media
import id.racik.editor.model.Klip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun izinDiminta(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(
        Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
    )
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_IMAGES)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

@Composable
fun LayarGaleri(
    onTutup: () -> Unit,
    onSelesai: (List<Klip>) -> Unit,
    judul: String = "Pilih dari galeri",
    labelTombol: String = "Tambah",
    hanyaVideo: Boolean = false,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    fun punyaIzin() = izinDiminta().any {
        ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED
    }

    var izin by remember { mutableStateOf(punyaIzin()) }
    var sudahMinta by remember { mutableStateOf(false) }
    var muatUlang by remember { mutableIntStateOf(0) }
    var semua by remember { mutableStateOf<List<Media>?>(null) }
    var tab by remember { mutableIntStateOf(1) }
    if (hanyaVideo && tab != 1) tab = 1
    var album by remember { mutableStateOf<String?>(null) }
    var menuAlbum by remember { mutableStateOf(false) }
    var sibuk by remember { mutableStateOf(false) }
    var dibaca by remember { mutableIntStateOf(0) }
    val dipilih = remember { mutableStateListOf<Media>() }

    val minta = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        sudahMinta = true
        izin = punyaIzin()
        muatUlang++
    }

    fun selesai(uris: List<Uri>) {
        if (sibuk) return
        sibuk = true
        scope.launch {
            dibaca = 0
            val klip = withContext(Dispatchers.IO) {
                uris.mapNotNull { u -> Galeri.keKlip(ctx, u).also { dibaca++ } }
                    .filter { !hanyaVideo || !it.foto }
            }
            sibuk = false
            if (klip.isEmpty()) Toast.makeText(ctx, "Berkas tidak bisa dibaca", Toast.LENGTH_SHORT).show()
            else {
                if (klip.size < uris.size) Toast.makeText(ctx, "${uris.size - klip.size} berkas dilewati", Toast.LENGTH_SHORT).show()
                onSelesai(klip)
            }
        }
    }

    val pemilihSistem = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(500)) { uris ->
        if (uris.isNotEmpty()) selesai(uris)
    }
    fun bukaPemilihSistem() = pemilihSistem.launch(
        PickVisualMediaRequest(
            if (hanyaVideo) ActivityResultContracts.PickVisualMedia.VideoOnly else ActivityResultContracts.PickVisualMedia.ImageAndVideo
        )
    )

    LaunchedEffect(Unit) { if (!izin) minta.launch(izinDiminta()) }
    LaunchedEffect(izin, muatUlang) {
        if (izin) semua = withContext(Dispatchers.IO) { Galeri.muat(ctx) }
    }

    BackHandler { onTutup() }

    val daftar = (semua ?: emptyList()).filter {
        (tab == 0 || (tab == 1 && !it.foto) || (tab == 2 && it.foto)) && (album == null || it.album == album)
    }

    Column(Modifier.fillMaxSize().background(Warna.Latar)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(CircleShape).clickable { onTutup() }, contentAlignment = Alignment.Center) { Ik("x", 26.dp) }
            T(judul, 17, FontWeight.Bold, modifier = Modifier.weight(1f), rata = androidx.compose.ui.text.style.TextAlign.Center)
            if (hanyaVideo) {
                val semuaDipilih = daftar.isNotEmpty() && dipilih.size >= daftar.size && dipilih.containsAll(daftar)
                Box(Modifier.clip(RoundedCornerShape(10.dp)).clickable {
                    if (semuaDipilih) dipilih.clear() else { dipilih.clear(); dipilih.addAll(daftar) }
                }.padding(6.dp)) {
                    T(if (semuaDipilih) "Hapus pilihan" else "Pilih semua", 14, FontWeight.Bold, Warna.Aksen)
                }
            } else {
                Box(Modifier.size(36.dp).clip(CircleShape).clickable { bukaPemilihSistem() }, contentAlignment = Alignment.Center) { Ik("photo", 22.dp, Warna.Teks2) }
            }
        }

        // tab Semua / Video / Foto
        Row(
            Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Warna.P2).padding(2.dp)
        ) {
            (if (hanyaVideo) listOf("Video") else listOf("Semua", "Video", "Foto")).forEachIndexed { j, s ->
                val i = if (hanyaVideo) 1 else j
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
                        .background(if (tab == i) Warna.P3 else Color.Transparent)
                        .clickable { tab = i }.padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) { T(s, 14, if (tab == i) FontWeight.Bold else FontWeight.Medium, if (tab == i) Warna.Teks else Warna.Teks2) }
            }
        }

        if (!izin) {
            Column(
                Modifier.weight(1f).fillMaxWidth().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Ik("photo", 48.dp, Warna.Teks3)
                Spacer(Modifier.height(12.dp))
                T("BRINGAS perlu izin membaca video dan foto di galeri.", 15, FontWeight.SemiBold, rata = androidx.compose.ui.text.style.TextAlign.Center, baris = 3)
                Spacer(Modifier.height(18.dp))
                TombolUtama("Izinkan akses", tinggi = 44.dp, ukuranTeks = 14) {
                    if (sudahMinta) {
                        ctx.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    } else minta.launch(izinDiminta())
                }
                Spacer(Modifier.height(10.dp))
                Box(Modifier.clip(RoundedCornerShape(20.dp)).clickable { bukaPemilihSistem() }.padding(12.dp)) {
                    T("Pakai pemilih bawaan HP", 14, FontWeight.Bold, Warna.Teks2)
                }
            }
        } else {

        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
                Row(Modifier.clip(RoundedCornerShape(8.dp)).clickable { menuAlbum = true }.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    T(album ?: "Semua album", 15, FontWeight.Bold)
                    Spacer(Modifier.width(4.dp))
                    Ik("down", 18.dp, Warna.Teks2)
                }
                DropdownMenu(menuAlbum, onDismissRequest = { menuAlbum = false }, modifier = Modifier.background(Warna.P2)) {
                    DropdownMenuItem(text = { T("Semua album", 14) }, onClick = { album = null; menuAlbum = false })
                    (semua ?: emptyList()).map { it.album }.distinct().forEach { a ->
                        DropdownMenuItem(text = { T(a, 14) }, onClick = { album = a; menuAlbum = false })
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            T("${daftar.size} berkas", 12, FontWeight.Medium, Warna.Teks2)
        }

        Box(Modifier.weight(1f)) {
            if (semua == null) {
                CircularProgressIndicator(Modifier.align(Alignment.Center), color = Warna.Aksen)
            } else if (daftar.isEmpty()) {
                T("Tidak ada berkas di sini", 14, FontWeight.Medium, Warna.Teks3, Modifier.align(Alignment.Center))
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(daftar, key = { it.uri.toString() }) { m ->
                        val nomor = dipilih.indexOf(m) + 1
                        Box(
                            Modifier.aspectRatio(0.76f).clip(RoundedCornerShape(6.dp)).background(Warna.P2)
                                .clickable { if (nomor > 0) dipilih.remove(m) else dipilih.add(m) }
                        ) {
                            AsyncImage(
                                model = ImageRequest.Builder(ctx).data(m.uri).size(320).build(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            if (!m.foto) {
                                Box(
                                    Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(9.dp))
                                        .background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 6.dp, vertical = 2.dp)
                                ) { T(formatDurasi(m.durasiMs), 11, FontWeight.Bold, Color.White) }
                            }
                            if (nomor > 0) {
                                Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.25f)).border(3.dp, Warna.Aksen, RoundedCornerShape(6.dp)))
                                Box(
                                    Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp).clip(CircleShape).background(Warna.Aksen),
                                    contentAlignment = Alignment.Center,
                                ) { T("$nomor", 12, FontWeight.ExtraBold, Color.White) }
                            } else {
                                Box(
                                    Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp).clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.25f)).border(1.6.dp, Color.White, CircleShape)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (dipilih.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().background(Warna.P1).padding(16.dp)) {
                val total = dipilih.sumOf { if (it.foto) Klip.FOTO_BAWAAN_MS else it.durasiMs }
                T("${dipilih.size} dipilih · total ${formatDurasi(total)}", 13, FontWeight.SemiBold, Warna.Teks2)
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(dipilih.toList(), key = { it.uri.toString() }) { m ->
                            Box(Modifier.size(54.dp)) {
                                AsyncImage(
                                    model = ImageRequest.Builder(ctx).data(m.uri).size(160).build(),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)),
                                )
                                Box(
                                    Modifier.align(Alignment.TopEnd).size(20.dp).clip(CircleShape).background(Warna.P3)
                                        .clickable { dipilih.remove(m) },
                                    contentAlignment = Alignment.Center,
                                ) { Ik("x", 12.dp) }
                            }
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    if (sibuk) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(28.dp), color = Warna.Aksen)
                            Spacer(Modifier.width(8.dp))
                            T("$dibaca/${dipilih.size}", 13, FontWeight.Bold, Warna.Teks2)
                        }
                    } else {
                        TombolUtama("$labelTombol (${dipilih.size})", tinggi = 48.dp) { selesai(dipilih.map { it.uri }) }
                    }
                }
            }
        }
        }
    }
}
