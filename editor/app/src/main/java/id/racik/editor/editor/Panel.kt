package id.racik.editor.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.racik.editor.model.Klip
import id.racik.editor.model.Rasio
import id.racik.editor.ui.Ik
import id.racik.editor.ui.T
import id.racik.editor.ui.Warna
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

private val TITIK = listOf(0f to 0.1f, 0.3f to 1f, 0.5f to 2f, 0.75f to 5f, 1f to 10f)

fun posKeKecepatan(p: Float): Float {
    val q = p.coerceIn(0f, 1f)
    for (i in 0 until TITIK.lastIndex) {
        val (p0, s0) = TITIK[i]
        val (p1, s1) = TITIK[i + 1]
        if (q <= p1) {
            val f = (q - p0) / (p1 - p0)
            val s = exp(ln(s0) + (ln(s1) - ln(s0)) * f)
            return ((s * 10).roundToInt() / 10f).coerceIn(0.1f, 10f)
        }
    }
    return 10f
}

fun kecepatanKePos(s: Float): Float {
    val v = s.coerceIn(0.1f, 10f)
    for (i in 0 until TITIK.lastIndex) {
        val (p0, s0) = TITIK[i]
        val (p1, s1) = TITIK[i + 1]
        if (v <= s1) {
            val f = (ln(v) - ln(s0)) / (ln(s1) - ln(s0))
            return p0 + (p1 - p0) * f
        }
    }
    return 1f
}

@Composable
private fun warnaSlider() = SliderDefaults.colors(
    thumbColor = Color.White,
    activeTrackColor = Warna.Aksen,
    inactiveTrackColor = Warna.P3,
    activeTickColor = Color.Transparent,
    inactiveTickColor = Color.Transparent,
)

@Composable
private fun warnaSwitch() = SwitchDefaults.colors(
    checkedThumbColor = Color.White,
    checkedTrackColor = Warna.Aksen,
    checkedBorderColor = Warna.Aksen,
    uncheckedThumbColor = Warna.Teks2,
    uncheckedTrackColor = Warna.P3,
    uncheckedBorderColor = Warna.P3,
)

@Composable
fun KerangkaPanel(judul: String, nilai: String?, onTutup: () -> Unit, isi: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
            .background(Warna.P1)
            .padding(horizontal = 20.dp)
            .padding(top = 8.dp, bottom = 16.dp)
    ) {
        Box(Modifier.align(Alignment.CenterHorizontally).width(36.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Warna.P3))
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(judul, 17, FontWeight.ExtraBold)
            if (nilai != null) {
                Spacer(Modifier.width(10.dp))
                T(nilai, 17, FontWeight.ExtraBold, Warna.Aksen)
            }
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .size(width = 46.dp, height = 32.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Warna.Aksen)
                    .clickable(onClick = onTutup),
                contentAlignment = Alignment.Center,
            ) { Ik("check", 22.dp, Color.White) }
        }
        Spacer(Modifier.height(12.dp))
        isi()
    }
}

@Composable
fun PanelKecepatan(state: EditorState, k: Klip, onTutup: () -> Unit) {
    DisposableEffect(Unit) {
        state.mulaiSesi()
        onDispose { state.akhiriSesi() }
    }
    KerangkaPanel("Kecepatan", formatKecepatan(k.kecepatan), onTutup) {
        Slider(
            value = kecepatanKePos(k.kecepatan),
            onValueChange = { p -> state.ubahKlip(k.id) { it.copy(kecepatan = posKeKecepatan(p)) } },
            colors = warnaSlider(),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("0.1x", "1x", "2x", "5x", "10x").forEach { T(it, 11, FontWeight.SemiBold, Warna.Teks2) }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Warna.P2).padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            T("${id.racik.editor.ui.formatWaktu(k.panjangMs)} → ${id.racik.editor.ui.formatWaktu(k.tampilMs)}", 13, FontWeight.SemiBold, Warna.Teks2)
            Spacer(Modifier.weight(1f))
            T("Jaga nada suara", 13, FontWeight.SemiBold)
            Spacer(Modifier.width(10.dp))
            Switch(
                checked = k.jagaNada,
                onCheckedChange = { v -> state.ubahKlip(k.id) { it.copy(jagaNada = v) } },
                colors = warnaSwitch(),
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0.5f, 1f, 1.5f, 2f, 3f).forEach { s ->
                ChipKecil(formatKecepatan(s), k.kecepatan == s) { state.ubahKlip(k.id) { it.copy(kecepatan = s) } }
            }
        }
    }
}

@Composable
fun PanelVolume(state: EditorState, k: Klip, onTutup: () -> Unit) {
    DisposableEffect(Unit) {
        state.mulaiSesi()
        onDispose { state.akhiriSesi() }
    }
    val persen = (k.volume * 100).roundToInt()
    KerangkaPanel("Volume", "$persen%", onTutup) {
        Slider(
            value = k.volume,
            onValueChange = { v -> state.ubahKlip(k.id) { it.copy(volume = ((v * 100).roundToInt() / 100f)) } },
            valueRange = 0f..2f,
            colors = warnaSlider(),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("0%", "100%", "200%").forEach { T(it, 11, FontWeight.SemiBold, Warna.Teks2) }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChipKecil("Bisu", k.volume == 0f) { state.ubahKlip(k.id) { it.copy(volume = 0f) } }
            ChipKecil("50%", k.volume == 0.5f) { state.ubahKlip(k.id) { it.copy(volume = 0.5f) } }
            ChipKecil("100%", k.volume == 1f) { state.ubahKlip(k.id) { it.copy(volume = 1f) } }
            ChipKecil("150%", k.volume == 1.5f) { state.ubahKlip(k.id) { it.copy(volume = 1.5f) } }
        }
        if (k.volume > 1f) {
            Spacer(Modifier.height(8.dp))
            T("Di atas 100% terdengar di hasil ekspor; pratinjau berhenti di 100%.", 11, FontWeight.Medium, Warna.Teks3, baris = 2)
        }
    }
}

@Composable
fun PanelRasio(state: EditorState, onTutup: () -> Unit) {
    val p = state.proyek
    KerangkaPanel("Rasio", p.rasio.label, onTutup) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Rasio.entries.forEach { r ->
                val on = p.rasio == r
                Column(
                    Modifier
                        .width(64.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (on) Warna.P3 else Warna.P2)
                        .border(1.8.dp, if (on) Warna.Aksen else Warna.P2, RoundedCornerShape(12.dp))
                        .clickable { state.ubah(p.copy(rasio = r)) }
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val (w, h) = if (r == Rasio.ASLI) 18 to 22 else {
                        val sk = 26f / maxOf(r.w, r.h)
                        (r.w * sk).roundToInt() to (r.h * sk).roundToInt()
                    }
                    Box(Modifier.height(28.dp), contentAlignment = Alignment.Center) {
                        Box(
                            Modifier.size(w.dp, h.dp)
                                .border(1.8.dp, if (on) Warna.Aksen else Warna.Teks2, RoundedCornerShape(3.dp))
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    T(r.label, 12, FontWeight.Bold, if (on) Warna.Teks else Warna.Teks2)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        T(p.rasio.keterangan, 12, FontWeight.Medium, Warna.Teks3)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChipKecil("Penuhi layar", p.penuhi) { state.ubah(p.copy(penuhi = true)) }
            ChipKecil("Muat (latar hitam)", !p.penuhi) { state.ubah(p.copy(penuhi = false)) }
        }
    }
}

@Composable
fun PanelUrutan(state: EditorState, k: Klip, onTutup: () -> Unit) {
    val i = state.proyek.klip.indexOfFirst { it.id == k.id }
    val n = state.proyek.klip.size
    KerangkaPanel("Urutan", "Klip ${i + 1} dari $n", onTutup) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TombolPanel("left", "Ke kiri", Modifier.weight(1f), i > 0) { state.geser(-1) }
            TombolPanel("right", "Ke kanan", Modifier.weight(1f), i < n - 1) { state.geser(1) }
        }
    }
}

@Composable
private fun TombolPanel(ikon: String, label: String, modifier: Modifier, aktif: Boolean, onClick: () -> Unit) {
    Row(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Warna.P2)
            .clickable(enabled = aktif, onClick = onClick)
            .padding(vertical = 14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val w = if (aktif) Warna.Teks else Warna.Teks3
        Ik(ikon, 20.dp, w)
        Spacer(Modifier.width(8.dp))
        T(label, 14, FontWeight.Bold, w)
    }
}

@Composable
fun ChipKecil(label: String, dipilih: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (dipilih) Warna.Aksen else Warna.P2)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        T(label, 12, FontWeight.Bold, if (dipilih) Color.White else Warna.Teks2)
    }
}
