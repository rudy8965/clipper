package id.voicestudio.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

val LATAR = Color(0xFF12141C)
val KARTU = Color(0xFF202430)
val KARTU2 = Color(0xFF373C4E)
val JINGGA = Color(0xFFFFAA28)
val TEKS = Color(0xFFF0F0F5)
val REDUP = Color(0xFF969BAA)
val HIJAU = Color(0xFF50C878)
val MERAH = Color(0xFFFF6B6B)

class MainActivity : ComponentActivity() {
    private val vm: VsModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        terimaTeks(intent)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = JINGGA, background = LATAR, surface = KARTU)) {
                Layar(vm)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        terimaTeks(intent)
    }

    private fun terimaTeks(i: Intent?) {
        if (i?.action == Intent.ACTION_SEND) i.getStringExtra(Intent.EXTRA_TEXT)?.let { vm.ubahNaskah(it) }
    }
}

@Composable
fun Layar(vm: VsModel) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(vm.pesan) { vm.pesan?.let { snack.showSnackbar(it); vm.pesan = null } }
    Scaffold(
        containerColor = LATAR,
        snackbarHost = { SnackbarHost(snack) },
        topBar = { Kepala(tab, vm) },
        bottomBar = {
            NavigationBar(containerColor = Color(0xFF1A1D28)) {
                listOf("Naskah", "Suara", "Hasil").forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = tab == i, onClick = { tab = i },
                        icon = {}, modifier = Modifier.testTag("tab_$t"),
                        label = { Text(t, fontSize = 16.sp, fontWeight = if (tab == i) FontWeight.Bold else FontWeight.Medium) },
                        colors = NavigationBarItemDefaults.colors(selectedTextColor = JINGGA, unselectedTextColor = REDUP, indicatorColor = Color.Transparent),
                    )
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                0 -> LayarNaskah(vm) { tab = 1 }
                1 -> LayarSuara(vm) { vm.buatSemua(); tab = 2 }
                else -> LayarHasil(vm)
            }
        }
    }
}

@Composable
fun Kepala(tab: Int, vm: VsModel) {
    Column(Modifier.fillMaxWidth().background(Color(0xFF1A1D28)).statusBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Text("VoiceStudio Arga", color = JINGGA, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(listOf("1. Tempel naskah", "2. Suara tiap tokoh", "3. Hasil")[tab], color = TEKS, fontSize = 17.sp, modifier = Modifier.weight(1f))
            val (t, w) = when {
                vm.galatMesin != null -> "mesin gagal" to MERAH
                !vm.mesinSiap -> "menyiapkan mesin..." to REDUP
                else -> "offline · gratis · ${vm.naratorTersedia.size} suara" to HIJAU
            }
            Text(t, color = w, fontSize = 13.sp, modifier = Modifier.testTag("status_mesin"))
        }
    }
}

@Composable
fun Kartu(modifier: Modifier = Modifier, isi: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(KARTU).padding(16.dp), content = isi)
}

@Composable
fun TombolBesar(teks: String, aktif: Boolean = true, utama: Boolean = true, tag: String = "", onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = aktif,
        modifier = Modifier.fillMaxWidth().height(56.dp).testTag(tag),
        shape = RoundedCornerShape(28.dp),
        colors = ButtonDefaults.buttonColors(containerColor = if (utama) JINGGA else KARTU2, contentColor = if (utama) Color(0xFF141414) else TEKS),
    ) { Text(teks, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
}

@Composable
fun TombolPutar(aktif: Boolean, sedang: Boolean = false, besar: Boolean = true, tag: String = "", onClick: () -> Unit) {
    val ukuran = if (besar) 48.dp else 40.dp
    Box(
        Modifier.size(ukuran).clip(CircleShape).background(if (besar) JINGGA else KARTU2).clickable(enabled = aktif, onClick = onClick).testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        if (sedang) Box(Modifier.size(14.dp).background(if (besar) Color(0xFF141414) else TEKS))
        else Icon(Icons.Filled.PlayArrow, null, tint = if (besar) Color(0xFF141414) else TEKS)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LayarNaskah(vm: VsModel, lanjut: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = vm.naskah, onValueChange = { vm.ubahNaskah(it) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 280.dp).testTag("naskah"),
            placeholder = { Text("Narator: Malam itu rumah sangat sepi.\nArga: Bah, game ini buatan Abah?\nAbah: Itu rahasia, Ga.", color = REDUP) },
            colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = KARTU, unfocusedContainerColor = KARTU, focusedTextColor = TEKS, unfocusedTextColor = TEKS),
            shape = RoundedCornerShape(16.dp),
        )
        Text("Format: Nama: kalimat. Dialog bertanda kutip juga dikenali. Angka dibaca jadi kata.", color = REDUP, fontSize = 13.sp)
        Kartu {
            Text("Terdeteksi otomatis", color = TEKS, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text("${vm.tokoh.size} tokoh · ${vm.kalimat.size} kalimat", color = REDUP, fontSize = 16.sp, modifier = Modifier.testTag("jumlah"))
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                vm.tokoh.forEach { t ->
                    Text(t, color = TEKS, fontSize = 14.sp, modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(KARTU2).padding(horizontal = 14.dp, vertical = 8.dp))
                }
            }
        }
        if (vm.naskah.isNotEmpty()) {
            TextButton(onClick = { vm.ubahNaskah("") }) { Text("Kosongkan naskah", color = REDUP) }
        }
        TombolBesar("Lanjut pilih suara", aktif = vm.kalimat.isNotEmpty(), tag = "lanjut", onClick = lanjut)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LayarSuara(vm: VsModel, buat: () -> Unit) {
    var pilihUntuk by remember { mutableStateOf<String?>(null) }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp).testTag("daftar_suara"), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 16.dp)) {
        if (vm.tokoh.isEmpty()) item { Text("Tempel naskah dulu di halaman Naskah.", color = REDUP) }
        items(vm.tokoh, key = { it }) { t ->
            val kode = vm.pilihan[t] ?: "-"
            Kartu {
                Text(t, color = TEKS, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(KARTU2).clickable { pilihUntuk = t }
                            .padding(horizontal = 14.dp, vertical = 12.dp).testTag("pilih_$t"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(Narator.pendek(kode), color = TEKS, fontSize = 16.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("▼", color = REDUP, fontSize = 12.sp)
                    }
                    Spacer(Modifier.width(12.dp))
                    TombolPutar(aktif = vm.mesinSiap && vm.contohDibuat == null, sedang = vm.diputar == "contoh:$kode", tag = "contoh_$t") { vm.dengarContoh(kode, t) }
                }
                val v = vm.kecepatan[t] ?: 1f
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Kecepatan ${"%.2f".format(v)}x", color = REDUP, fontSize = 14.sp, modifier = Modifier.width(130.dp))
                    Slider(value = v, onValueChange = { vm.aturKecepatan(t, (Math.round(it * 20) / 20f)) }, valueRange = 0.8f..1.3f, modifier = Modifier.testTag("cepat_$t"))
                }
                if (vm.contohDibuat != null && vm.contohDibuat == kode) Text("Membuat contoh...", color = REDUP, fontSize = 13.sp)
            }
        }
        item {
            Kartu {
                Text("Jeda antar kalimat ${"%.1f".format(vm.jeda)} detik", color = TEKS, fontSize = 15.sp)
                Slider(value = vm.jeda, onValueChange = { vm.aturJeda(Math.round(it * 10) / 10f) }, valueRange = 0.1f..1.5f)
                Text("Kualitas", color = TEKS, fontSize = 15.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Cepat" to 5, "Normal" to 8, "Halus" to 16).forEach { (n, l) ->
                        FilterChip(selected = vm.langkah == l, onClick = { vm.aturLangkah(l) }, label = { Text(n) }, modifier = Modifier.testTag("kualitas_$n"))
                    }
                }
            }
        }
        item(key = "tombol_buat") {
            if (vm.galatMesin != null) Text("Mesin suara gagal dimuat: ${vm.galatMesin}", color = MERAH)
            TombolBesar(
                if (vm.mesinSiap) "Buat suara (${vm.kalimat.size} kalimat)" else "Menyiapkan mesin...",
                aktif = vm.mesinSiap && vm.kalimat.isNotEmpty() && !vm.sedangJalan, tag = "buat", onClick = buat,
            )
        }
    }
    pilihUntuk?.let { t ->
        Dialog(onDismissRequest = { pilihUntuk = null }) {
            Column(Modifier.clip(RoundedCornerShape(20.dp)).background(LATAR).padding(16.dp).verticalScroll(rememberScrollState())) {
                Text("Pilih suara untuk: $t", color = TEKS, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("Semua ${vm.naratorTersedia.size} narator bebas dipilih.", color = REDUP, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                vm.naratorTersedia.forEach { kode ->
                    val dipilih = vm.pilihan[t] == kode
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(14.dp))
                            .background(if (dipilih) Color(0xFF463A1E) else KARTU).clickable { vm.pilihSuara(t, kode); pilihUntuk = null }
                            .padding(horizontal = 14.dp, vertical = 10.dp).testTag("narator_$kode"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(kode, color = JINGGA, fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.width(48.dp))
                        Text(Narator.keterangan(kode), color = TEKS, fontSize = 15.sp, modifier = Modifier.weight(1f))
                        TombolPutar(aktif = vm.contohDibuat == null, sedang = vm.diputar == "contoh:$kode", besar = false, tag = "dengar_$kode") { vm.dengarContoh(kode, t) }
                    }
                }
            }
        }
    }
}

@Composable
fun LayarHasil(vm: VsModel) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(12.dp))
        Kartu {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val teks = when {
                    vm.baris.isEmpty() -> "Belum ada suara. Buat dulu di halaman Suara."
                    vm.sedangJalan -> "Membuat suara di HP..."
                    else -> "Selesai · ${"%.0f".format(vm.gabunganDurasi)} detik suara"
                }
                Text(teks, color = REDUP, fontSize = 15.sp, modifier = Modifier.weight(1f).testTag("status_hasil"))
                if (vm.baris.isNotEmpty()) Text("${vm.selesai}/${vm.baris.size}", color = HIJAU, fontWeight = FontWeight.Bold)
            }
            if (vm.baris.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(progress = { vm.selesai.toFloat() / vm.baris.size }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)), color = HIJAU, trackColor = KARTU2)
            }
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(vm.baris, key = { it.no }) { b ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(KARTU).padding(12.dp).testTag("baris_${b.no}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TombolPutar(aktif = b.status == Status.JADI, sedang = vm.diputar == "baris:${b.no}", besar = false, tag = "putar_${b.no}") { vm.putar(b.no) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        val ket = when (b.status) {
                            Status.ANTRE -> "menunggu"
                            Status.PROSES -> "sedang dibuat..."
                            Status.JADI -> "%.1f dtk".format(b.durasi)
                            Status.GAGAL -> "gagal: ${b.galat}"
                        }
                        Text("%02d · %s · %s".format(b.no, b.tokoh, vm.pilihan[b.tokoh] ?: ""), color = JINGGA, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(PemecahNaskah.buangTag(b.teks), color = TEKS, fontSize = 16.sp)
                        Text(ket, color = if (b.status == Status.GAGAL) MERAH else REDUP, fontSize = 12.sp)
                    }
                    IconButton(onClick = { vm.ulangi(b.no) }, enabled = !vm.sedangJalan && b.status != Status.ANTRE, modifier = Modifier.testTag("ulangi_${b.no}")) {
                        Icon(Icons.Filled.Refresh, "Ulangi", tint = REDUP)
                    }
                }
            }
        }
        if (vm.baris.isNotEmpty()) {
            Text("↻ = buat ulang satu kalimat dengan intonasi lain", color = REDUP, fontSize = 12.sp, modifier = Modifier.padding(vertical = 6.dp))
            val siap = vm.gabungan != null && !vm.sedangJalan
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TombolPutar(aktif = siap, sedang = vm.diputar == "gabungan", tag = "putar_gabungan") { vm.putarGabungan() }
                Box(Modifier.weight(1f)) { TombolBesar("Simpan M4A gabungan", aktif = siap, tag = "simpan_m4a") { vm.simpan("m4a") } }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) { TombolBesar("WAV", aktif = siap, utama = false, tag = "simpan_wav") { vm.simpan("wav") } }
                Box(Modifier.weight(1f)) { TombolBesar("ZIP per kalimat", aktif = siap, utama = false, tag = "simpan_zip") { vm.simpan("zip") } }
            }
            TextButton(onClick = { vm.simpan("m4a", bagikan = true) }, enabled = siap, modifier = Modifier.fillMaxWidth().testTag("bagikan")) { Text("Bagikan M4A", color = JINGGA) }
            vm.tersimpanDi?.let { Text("Terakhir tersimpan: $it", color = HIJAU, fontSize = 12.sp, modifier = Modifier.testTag("tersimpan")) }
            Spacer(Modifier.height(8.dp))
        }
    }
}
