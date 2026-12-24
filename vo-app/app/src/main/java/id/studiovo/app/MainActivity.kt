package id.studiovo.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

// warna dari rancangan
val Latar = Color(0xFF10111A)
val Kartu = Color(0xFF1C1E29)
val Kartu2 = Color(0xFF262937)
val Garis = Color(0xFF343848)
val Teks1 = Color(0xFFF0F1F6)
val Teks2 = Color(0xFFA0A4B6)
val Teks3 = Color(0xFF6E7284)
val Oranye = Color(0xFFFF8A3D)
val OranyeMuda = Color(0xFFFFBA78)
val OranyeGelap = Color(0xFF3C261A)
val Hijau = Color(0xFF58D68D)
val Biru = Color(0xFF6EA0FF)
val Merah = Color(0xFFFF6363)

fun warnaTokoh(t: String): Color = when {
    t == PemecahNaskah.NARATOR || t == PemecahNaskah.AKU -> Teks2
    else -> listOf(Biru, Color(0xFFFF78AA), Hijau, Color(0xFFC79BFF), Color(0xFFFFD166), Color(0xFF4DD0E1))[(t.hashCode() and 0x7fffffff) % 6]
}

fun menitDetik(d: Double): String { val s = Math.round(d).toInt(); return "%d:%02d".format(s / 60, s % 60) }

class MainActivity : ComponentActivity() {
    private val vm: VoModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        terimaBagikan(intent)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Oranye, background = Latar, surface = Kartu, onSurface = Teks1)) {
                Aplikasi(vm)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        terimaBagikan(intent)
    }

    private fun terimaBagikan(i: Intent?) {
        if (i?.action == Intent.ACTION_SEND) i.getStringExtra(Intent.EXTRA_TEXT)?.let { if (!vm.sedangJalan) { vm.voBaru(); vm.naskah = it } }
    }
}

@Composable
fun Aplikasi(vm: VoModel) {
    var tab by rememberSaveable { mutableIntStateOf(if (vm.kunci.isBlank()) 3 else 0) }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(vm.pesan) {
        vm.pesan?.let { snack.showSnackbar(it, withDismissAction = true); vm.pesan = null }
    }
    Scaffold(
        containerColor = Latar,
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            NavigationBar(containerColor = Color(0xFF181A24)) {
                val item = listOf("Naskah" to Icons.AutoMirrored.Filled.List, "Tokoh" to Icons.Filled.Person, "Hasil" to Icons.Filled.PlayArrow, "Atur" to Icons.Filled.Settings)
                item.forEachIndexed { i, (nama, ikon) ->
                    NavigationBarItem(
                        selected = tab == i, onClick = { tab = i },
                        icon = { Icon(ikon, contentDescription = nama) }, label = { Text(nama) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Oranye, selectedTextColor = Oranye, indicatorColor = OranyeGelap,
                            unselectedIconColor = Teks3, unselectedTextColor = Teks3,
                        ),
                    )
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize().background(Latar)) {
            when (tab) {
                0 -> LayarNaskah(vm) { tab = it }
                1 -> LayarTokoh(vm)
                2 -> LayarHasil(vm)
                else -> LayarAtur(vm) { tab = 0 }
            }
        }
    }
}

@Composable
fun Judul(teks: String, sub: String? = null) {
    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp)) {
        Text(teks, color = Teks1, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        if (sub != null) Text(sub, color = Teks2, fontSize = 14.sp)
    }
}

@Composable
fun KotakKartu(modifier: Modifier = Modifier, garis: Color? = null, isi: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Kartu)
            .then(if (garis != null) Modifier.border(1.5.dp, garis, RoundedCornerShape(18.dp)) else Modifier)
            .padding(14.dp),
        content = isi,
    )
}

@Composable
fun Tombol(teks: String, modifier: Modifier = Modifier, utama: Boolean = true, aktif: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = aktif, modifier = modifier.heightIn(min = 52.dp), shape = RoundedCornerShape(50),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (utama) Oranye else Kartu2, contentColor = if (utama) Color(0xFF19100A) else Teks1,
            disabledContainerColor = Kartu2, disabledContentColor = Teks3,
        ),
    ) { Text(teks, fontWeight = FontWeight.Bold, fontSize = 16.sp, textAlign = TextAlign.Center) }
}

@Composable
fun Kuota(vm: VoModel) {
    val k = vm.kuota ?: return
    val sisa = (k.batas - k.terpakai).coerceAtLeast(0)
    KotakKartu(Modifier.padding(horizontal = 16.dp)) {
        Text("Kuota ElevenLabs bulan ini", color = Teks2, fontSize = 12.sp)
        Text("%,d dari %,d karakter tersisa".format(sisa, k.batas).replace(',', '.'), color = Teks1, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { if (k.batas > 0) sisa.toFloat() / k.batas else 0f },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)), color = Oranye, trackColor = Kartu2,
            drawStopIndicator = {},
        )
    }
}

@Composable
fun ChipTokoh(tokoh: String, onClick: (() -> Unit)? = null) {
    val c = warnaTokoh(tokoh)
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(c.copy(alpha = 0.18f)).then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(c))
        Spacer(Modifier.width(6.dp))
        Text(tokoh, color = c, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        if (onClick != null) { Spacer(Modifier.width(6.dp)); Text("ubah", color = Teks3, fontSize = 12.sp) }
    }
}

// ---------------- Naskah ----------------

@Composable
fun LayarNaskah(vm: VoModel, keTab: (Int) -> Unit) {
    if (vm.sedangJalan && vm.langkah in 0..4 && vm.kalimat.none { it.status == Status.JADI && it.versi > 0 }) {
        LayarProses(vm); return
    }
    if (vm.kalimat.isEmpty()) { LayarTempel(vm, keTab); return }

    var dipilih by remember { mutableIntStateOf(-1) }
    var ubahTeks by remember { mutableIntStateOf(-1) }
    var ubahTokoh by remember { mutableIntStateOf(-1) }

    Column(Modifier.fillMaxSize()) {
        Judul("Naskah", "${vm.kalimat.size} kalimat  ·  ${vm.daftarTokoh().size} tokoh  ·  ${vm.kalimat.sumOf { it.teks.length }} karakter")
        Kuota(vm)
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 10.dp)) {
            itemsIndexed(vm.kalimat) { i, b ->
                KotakKartu(
                    Modifier.clickable { dipilih = if (dipilih == i) -1 else i },
                    garis = when { b.status == Status.PROSES -> Oranye; dipilih == i -> OranyeMuda; b.status == Status.GAGAL -> Merah; else -> null },
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${i + 1}", color = Teks3, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(8.dp))
                        ChipTokoh(b.tokoh) { ubahTokoh = i }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(b.teks, color = Teks1, fontSize = 16.sp, modifier = Modifier.weight(1f).clickable { ubahTeks = i })
                        Spacer(Modifier.width(8.dp))
                        when (b.status) {
                            Status.JADI -> {
                                IconButton(onClick = { if (vm.diputar == b.berkas) vm.berhentiPutar() else vm.putar(b.berkas) },
                                    modifier = Modifier.size(42.dp).clip(CircleShape).background(Oranye)) {
                                    Icon(if (vm.diputar == b.berkas) Icons.Filled.Close else Icons.Filled.PlayArrow, "Putar", tint = Color(0xFF19100A))
                                }
                                Spacer(Modifier.width(6.dp))
                                IconButton(onClick = { vm.buatUlang(i) }, enabled = !vm.sedangJalan,
                                    modifier = Modifier.size(42.dp).clip(CircleShape).background(Kartu2)) {
                                    Icon(Icons.Filled.Refresh, "Buat ulang", tint = Teks1)
                                }
                            }
                            Status.PROSES -> CircularProgressIndicator(Modifier.size(32.dp), color = Oranye, strokeWidth = 3.dp)
                            else -> IconButton(onClick = { vm.buatUlang(i) }, enabled = !vm.sedangJalan,
                                modifier = Modifier.size(42.dp).clip(CircleShape).background(Kartu2)) { Icon(Icons.Filled.Refresh, "Buat", tint = Teks1) }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    val (lab, warna) = when (b.status) {
                        Status.JADI -> "Jadi ${menitDetik(b.durasi)}" to Hijau
                        Status.PROSES -> "Membuat suara…" to Oranye
                        Status.GAGAL -> (b.galat ?: "Gagal") to Merah
                        Status.BELUM -> "Belum dibuat" to Teks3
                    }
                    Text(lab, color = warna, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (dipilih in vm.kalimat.indices) {
            Text("Sisipkan ke kalimat ${dipilih + 1}", color = Teks2, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 16.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp)) {
                listOf("[whispers]", "[laughs]", "[shouts]", "[sighs]", "[excited]", "[sad]", "[curious]", "[crying]", "jeda", "TEKANAN").forEach { t ->
                    AssistChip(onClick = { vm.sisipTag(dipilih, t) }, label = { Text(if (t == "jeda") "jeda …" else t) },
                        modifier = Modifier.padding(horizontal = 4.dp),
                        colors = AssistChipDefaults.assistChipColors(containerColor = if (t.startsWith("[")) OranyeGelap else Kartu2, labelColor = if (t.startsWith("[")) OranyeMuda else Teks1),
                        border = null)
                }
            }
        }
        val belum = vm.kalimat.count { it.status != Status.JADI }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tombol("VO baru", Modifier.weight(1f), utama = false, aktif = !vm.sedangJalan) { vm.voBaru() }
            if (belum > 0) Tombol("Buat $belum kalimat", Modifier.weight(1.4f), aktif = !vm.sedangJalan) { vm.buatYangBelum() }
            else Tombol("Gabung & simpan", Modifier.weight(1.4f), aktif = !vm.sedangJalan) { vm.gabungLagi(); keTab(2) }
        }
    }

    if (ubahTeks in vm.kalimat.indices) {
        var t by remember(ubahTeks) { mutableStateOf(vm.kalimat[ubahTeks].teks) }
        AlertDialog(
            onDismissRequest = { ubahTeks = -1 },
            title = { Text("Ubah kalimat ${ubahTeks + 1}") },
            text = { OutlinedTextField(t, { t = it }, modifier = Modifier.fillMaxWidth(), minLines = 3) },
            confirmButton = { TextButton({ vm.ubahTeks(ubahTeks, t); ubahTeks = -1 }) { Text("Simpan") } },
            dismissButton = { TextButton({ ubahTeks = -1 }) { Text("Batal") } },
        )
    }
    if (ubahTokoh in vm.kalimat.indices) {
        var baru by remember(ubahTokoh) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { ubahTokoh = -1 },
            title = { Text("Siapa yang membaca kalimat ${ubahTokoh + 1}?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    (vm.daftarTokoh() + vm.tokohSuara.keys).distinct().filter { it != PemecahNaskah.TAK_DIKENAL }.forEach { t ->
                        Row(Modifier.fillMaxWidth().clickable { vm.ubahTokoh(ubahTokoh, t); ubahTokoh = -1 }.padding(vertical = 10.dp)) { ChipTokoh(t) }
                    }
                    OutlinedTextField(baru, { baru = it }, label = { Text("Tokoh baru") }, singleLine = true)
                }
            },
            confirmButton = { TextButton({ if (baru.isNotBlank()) vm.ubahTokoh(ubahTokoh, baru); ubahTokoh = -1 }) { Text(if (baru.isNotBlank()) "Pakai" else "Tutup") } },
        )
    }
}

@Composable
fun LayarTempel(vm: VoModel, keTab: (Int) -> Unit) {
    val papan = LocalClipboardManager.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Judul("VO Baru", "Tempel narasi, sisanya otomatis")
        Kuota(vm)
        if (vm.kunci.isBlank()) {
            KotakKartu(Modifier.padding(16.dp).clickable { keTab(3) }, garis = Oranye) {
                Text("Isi kunci API ElevenLabs dulu", color = Teks1, fontWeight = FontWeight.Bold)
                Text("Ketuk di sini untuk membuka layar Atur.", color = Teks2, fontSize = 13.sp)
            }
        }
        OutlinedTextField(
            vm.naskah, { vm.naskah = it },
            modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 260.dp),
            placeholder = { Text("Tempel narasi di sini.\n\nContoh:\nArga: \"Bundaaa! Kenapa remotnya dingin?\"\n\"Tanya Abah saja,\" kata Bunda sambil tertawa.", color = Teks3) },
            colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = Kartu, unfocusedContainerColor = Kartu, focusedBorderColor = Oranye, unfocusedBorderColor = Garis, focusedTextColor = Teks1, unfocusedTextColor = Teks1),
            shape = RoundedCornerShape(18.dp),
        )
        if (vm.naskah.isNotBlank()) {
            val n = PemecahNaskah.pecahKalimat(vm.naskah.replace('\n', ' ')).size
            Text("sekitar $n kalimat  ·  ${vm.naskah.length} karakter", color = Teks3, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 20.dp))
        }
        Tombol(if (vm.naskah.isBlank()) "Tempel & jadikan VO" else "Jadikan VO", Modifier.fillMaxWidth().padding(16.dp).height(64.dp), aktif = !vm.sedangJalan) {
            val teks = vm.naskah.ifBlank { papan.getText()?.text ?: "" }
            vm.jadikanVo(teks)
        }
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text("Satu ketukan, aplikasi langsung:", color = Teks2, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Spacer(Modifier.height(8.dp))
            listOf("Memecah narasi per kalimat", "Mengenali tokoh & dialog", "Menambah ekspresi (berbisik, tertawa)", "Memberi suara tiap tokoh", "Menggabung & menyimpan MP3").forEachIndexed { i, t ->
                Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(24.dp).clip(CircleShape).background(OranyeGelap), contentAlignment = Alignment.Center) { Text("${i + 1}", color = OranyeMuda, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    Spacer(Modifier.width(10.dp)); Text(t, color = Teks1, fontSize = 15.sp)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun LayarProses(vm: VoModel) {
    val total = vm.kalimat.size
    val jadi = vm.kalimat.count { it.status == Status.JADI }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Judul("Membuat VO…", vm.judul)
        KotakKartu(Modifier.padding(16.dp)) {
            Text(if (total > 0) "$jadi dari $total kalimat" else "Menyiapkan…", color = Teks1, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(progress = { if (total > 0) jadi.toFloat() / total else 0f }, modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)), color = Oranye, trackColor = Kartu2, drawStopIndicator = {})
        }
        val nama = listOf("Pecah per kalimat", "Kenali tokoh", "Tambah ekspresi", "Buat suara", "Gabung & simpan")
        nama.forEachIndexed { i, n ->
            KotakKartu(Modifier.padding(horizontal = 16.dp, vertical = 5.dp), garis = if (vm.langkah == i) Oranye else null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    when {
                        vm.langkah > i -> Box(Modifier.size(30.dp).clip(CircleShape).background(Hijau), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Check, null, tint = Latar) }
                        vm.langkah == i -> CircularProgressIndicator(Modifier.size(30.dp), color = Oranye, strokeWidth = 3.dp)
                        else -> Box(Modifier.size(30.dp).border(2.dp, Teks3, CircleShape))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(n, color = if (vm.langkah >= i) Teks1 else Teks3, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                        if (vm.keteranganLangkah[i].isNotBlank()) Text(vm.keteranganLangkah[i], color = Teks2, fontSize = 13.sp)
                    }
                }
            }
        }
        Text("Tokoh baru otomatis dapat suara dari akunmu. Hasilnya bisa diubah per kalimat setelah selesai.", color = Teks2, fontSize = 13.sp, modifier = Modifier.padding(20.dp))
        Tombol("Berhenti", Modifier.fillMaxWidth().padding(horizontal = 16.dp), utama = false) { vm.berhenti() }
        Spacer(Modifier.height(20.dp))
    }
}

// ---------------- Tokoh ----------------

@Composable
fun LayarTokoh(vm: VoModel) {
    val skop = rememberCoroutineScope()
    LaunchedEffect(Unit) { if (vm.suara.isEmpty() && vm.kunci.isNotBlank()) vm.segarkanAkun() }
    var pilihUntuk by remember { mutableStateOf<String?>(null) }
    val daftar = (vm.daftarTokoh() + vm.tokohSuara.keys).distinct()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Judul("Tokoh & Suara", if (vm.kalimat.isEmpty()) "Tokoh dikenali otomatis dari naskah" else "${vm.daftarTokoh().size} tokoh di naskah ini")
        if (vm.suara.isEmpty()) {
            KotakKartu(Modifier.padding(16.dp)) {
                Text(if (vm.kunci.isBlank()) "Isi kunci API dulu di layar Atur, lalu daftar suaramu muncul di sini." else "Memuat daftar suara dari akunmu…", color = Teks2)
                if (vm.kunci.isNotBlank()) TextButton({ skop.launch { vm.segarkanAkun() } }) { Text("Muat ulang") }
            }
        }
        daftar.forEach { t ->
            val n = vm.kalimat.count { it.tokoh == t }
            KotakKartu(Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val c = warnaTokoh(t)
                    Box(Modifier.size(46.dp).clip(CircleShape).background(c.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) { Text(t.take(1), color = c, fontWeight = FontWeight.Bold, fontSize = 20.sp) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t, color = Teks1, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text(if (t == PemecahNaskah.NARATOR) "$n kalimat · teks di luar dialog" else if (t == PemecahNaskah.AKU) "$n kalimat · dialog pencerita (aku)" else "$n kalimat · dialog $t", color = Teks2, fontSize = 12.sp)
                    }
                    Box(Modifier.clip(RoundedCornerShape(50)).background(Kartu2).clickable { pilihUntuk = t }.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(vm.namaSuara(vm.tokohSuara[t]) + "  ›", color = OranyeMuda, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                    IconButton({ vm.cobaSuaraTokoh(t) }) { Icon(Icons.Filled.PlayArrow, "Contoh suara", tint = Teks1) }
                }
            }
        }
        Text("Cara aplikasi mengenali dialog", color = Teks2, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 6.dp))
        KotakKartu(Modifier.padding(horizontal = 16.dp)) {
            Text("Arga: \"Kenapa remotnya dingin?\"  → suara Arga", color = Teks1, fontSize = 14.sp)
            Text("\"Tanya Abah saja,\" kata Bunda.  → suara Bunda", color = Teks1, fontSize = 14.sp)
            Text("\"Lho!\" teriakku.  → suara Aku (pencerita)", color = Teks1, fontSize = 14.sp)
            Text("Teks lain  → suara Narator", color = Teks1, fontSize = 14.sp)
        }
        Text("Model", color = Teks2, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 6.dp))
        Row(Modifier.padding(horizontal = 16.dp).clip(RoundedCornerShape(50)).background(Kartu).padding(4.dp)) {
            listOf(ElevenLabs.MODEL_V3 to "Eleven v3 (ekspresif)", ElevenLabs.MODEL_V2 to "Multilingual v2").forEach { (id, nama) ->
                val aktif = vm.model == id
                Box(Modifier.weight(1f).clip(RoundedCornerShape(50)).background(if (aktif) Oranye else Color.Transparent).clickable { vm.model = id; vm.simpanPengaturan() }.padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                    Text(nama, color = if (aktif) Color(0xFF19100A) else Teks2, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
        }
        Text("Tag ekspresi seperti [whispers] hanya berlaku di Eleven v3.", color = Teks3, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
        Geser("Kestabilan", when { vm.stabilitas < 0.25f -> "Ekspresif"; vm.stabilitas < 0.75f -> "Natural"; else -> "Stabil" }, vm.stabilitas, 0f..1f, if (vm.model == ElevenLabs.MODEL_V3) 1 else 0, "Lebih berekspresi", "Lebih stabil") { vm.stabilitas = it }
        Geser("Kecepatan", "%.2f×".format(vm.kecepatan), vm.kecepatan, 0.7f..1.2f, 9, "0.7×", "1.2×") { vm.kecepatan = it }
        Geser("Kemiripan suara", "${Math.round(vm.kemiripan * 100)}%", vm.kemiripan, 0f..1f, 0, "Rendah", "Tinggi") { vm.kemiripan = it }
        Text("Mengubah pengaturan ini membuat suara baru saat kamu menekan Buat, dan memakai kuota lagi.", color = Teks3, fontSize = 12.sp, modifier = Modifier.padding(20.dp))
    }
    pilihUntuk?.let { t ->
        AlertDialog(
            onDismissRequest = { pilihUntuk = null },
            title = { Text("Suara untuk $t") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    vm.suara.forEach { s ->
                        Column(Modifier.fillMaxWidth().clickable { vm.gantiSuaraTokoh(t, s.id); pilihUntuk = null }.padding(vertical = 10.dp)) {
                            Text(s.nama, color = if (vm.tokohSuara[t] == s.id) Oranye else Teks1, fontWeight = FontWeight.Bold)
                            if (s.keterangan.isNotBlank()) Text(s.keterangan, color = Teks2, fontSize = 12.sp)
                        }
                    }
                }
            },
            confirmButton = { TextButton({ pilihUntuk = null }) { Text("Tutup") } },
        )
    }
}

@Composable
fun Geser(judul: String, nilaiTeks: String, nilai: Float, rentang: ClosedFloatingPointRange<Float>, langkah: Int, kiri: String, kanan: String, ubah: (Float) -> Unit) {
    val vmSimpan = androidx.lifecycle.viewmodel.compose.viewModel<VoModel>()
    Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
        Row { Text(judul, color = Teks1, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f)); Text(nilaiTeks, color = Oranye, fontWeight = FontWeight.Bold) }
        Slider(nilai, ubah, valueRange = rentang, steps = langkah, onValueChangeFinished = { vmSimpan.simpanPengaturan() },
            colors = SliderDefaults.colors(thumbColor = Teks1, activeTrackColor = Oranye, inactiveTrackColor = Kartu2))
        Row { Text(kiri, color = Teks3, fontSize = 11.sp, modifier = Modifier.weight(1f)); Text(kanan, color = Teks3, fontSize = 11.sp) }
    }
}

// ---------------- Hasil ----------------

@Composable
fun LayarHasil(vm: VoModel) {
    val ctx = LocalContext.current
    val hasil = vm.hasil
    var posisi by remember { mutableIntStateOf(0) }
    LaunchedEffect(vm.diputar) { while (vm.diputar != null) { posisi = vm.posisiPutar(); delay(250) } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        val jadi = vm.kalimat.count { it.status == Status.JADI }
        Judul("Hasil", if (vm.kalimat.isEmpty()) "Belum ada VO" else "$jadi dari ${vm.kalimat.size} kalimat jadi" + (if (hasil != null) "  ·  ${menitDetik(vm.hasilDurasi)}" else ""))
        KotakKartu(Modifier.padding(16.dp)) {
            if (hasil == null) {
                Text(if (vm.kalimat.isEmpty()) "Tempel narasi di layar Naskah dulu." else "VO belum digabung.", color = Teks2)
            } else {
                val main = vm.diputar == hasil.absolutePath
                val dur = (vm.hasilDurasi * 1000).toInt().coerceAtLeast(1)
                LinearProgressIndicator(progress = { if (main) posisi.toFloat() / dur else 0f }, modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)), color = Oranye, trackColor = Kartu2, drawStopIndicator = {})
                Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    Text(menitDetik(if (main) posisi / 1000.0 else 0.0), color = Oranye, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Text(menitDetik(vm.hasilDurasi), color = Teks2, fontSize = 13.sp)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ vm.geserPutar(-10_000) }) { Text("−10 dtk", color = Teks2) }
                    IconButton({ if (main) vm.berhentiPutar() else vm.putar(hasil.absolutePath) }, Modifier.size(60.dp).clip(CircleShape).background(Oranye)) {
                        Icon(if (main) Icons.Filled.Close else Icons.Filled.PlayArrow, "Putar", tint = Color(0xFF19100A), modifier = Modifier.size(32.dp))
                    }
                    TextButton({ vm.geserPutar(10_000) }) { Text("+10 dtk", color = Teks2) }
                }
            }
        }
        Text("Jeda antarkalimat", color = Teks1, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 20.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0.2f to "Rapat 0,2", 0.4f to "Normal 0,4", 0.7f to "Lega 0,7").forEach { (j, nama) ->
                FilterChip(selected = vm.jeda == j, onClick = { vm.jeda = j; vm.simpanPengaturan() }, label = { Text("$nama dtk", maxLines = 1) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Oranye, selectedLabelColor = Color(0xFF19100A), containerColor = Kartu2, labelColor = Teks1))
            }
        }
        KotakKartu(Modifier.padding(16.dp)) {
            Text("Simpan ke", color = Teks1, fontWeight = FontWeight.SemiBold)
            Text(vm.tersimpanDi ?: "Download/VO/${vm.judul}.mp3", color = OranyeMuda, fontSize = 14.sp)
            if (vm.tersimpanDi != null) Text("Sudah tersimpan", color = Hijau, fontSize = 12.sp)
        }
        Tombol("Gabung & simpan MP3", Modifier.fillMaxWidth().padding(horizontal = 16.dp), aktif = !vm.sedangJalan && vm.kalimat.isNotEmpty() && vm.kalimat.all { it.status == Status.JADI }) { vm.gabungLagi() }
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tombol("Simpan per kalimat", Modifier.weight(1f), utama = false, aktif = vm.kalimat.any { it.status == Status.JADI }) { vm.simpanPerKalimat() }
            Tombol("Bagikan", Modifier.weight(1f), utama = false, aktif = hasil != null) { vm.bagikan(ctx) }
        }
        KotakKartu(Modifier.padding(horizontal = 16.dp)) {
            Text("Paket gratis ElevenLabs hanya untuk konten non-komersial dan wajib menyebut ElevenLabs, misalnya di deskripsi video.", color = OranyeMuda, fontSize = 13.sp)
        }
        Spacer(Modifier.height(24.dp))
    }
}

// ---------------- Atur ----------------

@Composable
fun LayarAtur(vm: VoModel, selesai: () -> Unit) {
    val skop = rememberCoroutineScope()
    var kunciBaru by remember { mutableStateOf("") }
    var ubah by remember { mutableStateOf(vm.kunci.isBlank()) }
    var cek by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Judul("Atur")
        KotakKartu(Modifier.padding(16.dp)) {
            Text("Kunci API ElevenLabs", color = Teks1, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Spacer(Modifier.height(8.dp))
            if (ubah) {
                OutlinedTextField(
                    kunciBaru, { kunciBaru = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("sk_…") }, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                Spacer(Modifier.height(8.dp))
                Tombol("Simpan kunci", Modifier.fillMaxWidth(), aktif = kunciBaru.isNotBlank()) {
                    vm.simpanKunci(kunciBaru); kunciBaru = ""; ubah = false
                    skop.launch { cek = if (vm.segarkanAkun()) "ok" else "gagal" }
                }
            } else {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Kartu2).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(vm.kunci.take(3) + "••••••••••••" + vm.kunci.takeLast(4), color = Teks2, modifier = Modifier.weight(1f))
                    Text("Ganti", color = Oranye, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { ubah = true })
                }
                Spacer(Modifier.height(8.dp))
                val tersambung = vm.suara.isNotEmpty()
                Text(if (tersambung) "● Tersambung · ${vm.suara.size} suara · disimpan hanya di HP ini" else if (cek == "gagal") "● Belum tersambung" else "● Memeriksa…",
                    color = if (tersambung) Hijau else if (cek == "gagal") Merah else Teks2, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                if (tersambung && vm.kalimat.isEmpty()) TextButton(selesai) { Text("Mulai buat VO  →", color = Oranye) }
            }
        }
        KotakKartu(Modifier.padding(horizontal = 16.dp)) {
            Text("Cara dapat kunci", color = Teks1, fontWeight = FontWeight.SemiBold)
            Text("Buka elevenlabs.io dan masuk, lalu Profil → API Keys → Create API Key. Salin kuncinya lalu tempel di sini. Kunci hanya dikirim ke ElevenLabs.", color = Teks2, fontSize = 13.sp)
        }
        KotakKartu(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Lewati keterangan dialog", color = Teks1, fontWeight = FontWeight.SemiBold)
                    Text("\"kata Bunda\" tidak ikut dibacakan narator", color = Teks2, fontSize = 12.sp)
                }
                Switch(vm.lewatiKeterangan, { vm.lewatiKeterangan = it; vm.simpanPengaturan() }, colors = SwitchDefaults.colors(checkedTrackColor = Oranye))
            }
        }
        KotakKartu(Modifier.padding(horizontal = 16.dp)) {
            Text("Folder simpan", color = Teks1, fontWeight = FontWeight.SemiBold)
            Text("Download/VO  ·  MP3 128 kbps", color = Teks2, fontSize = 13.sp)
        }
        Spacer(Modifier.height(24.dp))
    }
}
