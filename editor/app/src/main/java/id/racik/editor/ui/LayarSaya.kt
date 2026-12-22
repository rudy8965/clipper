package id.racik.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.racik.editor.BuildConfig
import id.racik.editor.media.Pengaturan

/** Tab Saya: info aplikasi dan pengaturan kunci AI (disimpan hanya di HP ini). */
@Composable
fun LayarSaya() {
    val ctx = LocalContext.current
    var eleven by remember { mutableStateOf(Pengaturan.kunciEleven(ctx)) }
    var gemini by remember { mutableStateOf(Pengaturan.kunciGemini(ctx)) }
    var mGambar by remember { mutableStateOf(Pengaturan.modelGambar(ctx)) }
    var mVideo by remember { mutableStateOf(Pengaturan.modelVideo(ctx)) }
    var pesan by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        T("BRINGAS ${BuildConfig.VERSION_NAME}", 20, FontWeight.ExtraBold)
        T("Editor video dan edit massal. Hasil ekspor tersimpan di galeri, folder Movies/BRINGAS. Proyek, resep dan template disimpan otomatis di HP.", 13, FontWeight.Medium, Warna.Teks2, baris = 4)
        Spacer(Modifier.height(6.dp))
        T("Pengaturan AI", 17, FontWeight.ExtraBold)
        T("Kunci API dipakai untuk fitur AI lewat internet (tiru suara, terjemah suara, gambar dan video). Kunci hanya disimpan di HP ini, dan biaya ditagih ke akun layanan masing-masing.", 12, FontWeight.Medium, Warna.Teks2, baris = 4)
        Kolom("Kunci API ElevenLabs", eleven, rahasia = true) { eleven = it }
        Kolom("Kunci API Google Gemini", gemini, rahasia = true) { gemini = it }
        Kolom("Model gambar Gemini", mGambar) { mGambar = it }
        Kolom("Model video Gemini", mVideo) { mVideo = it }
        TombolUtama("Simpan pengaturan", Modifier.fillMaxWidth(), tinggi = 46.dp) {
            Pengaturan.simpan(ctx, eleven, gemini, mGambar, mVideo)
            pesan = "Tersimpan."
        }
        pesan?.let { T(it, 13, FontWeight.Medium, Warna.Teks2) }
    }
}

@Composable
private fun Kolom(label: String, nilai: String, rahasia: Boolean = false, onUbah: (String) -> Unit) {
    Column {
        T(label, 12, FontWeight.SemiBold, Warna.Teks2)
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Warna.P2).padding(12.dp)) {
            BasicTextField(
                value = nilai, onValueChange = onUbah, singleLine = true,
                visualTransformation = if (rahasia) PasswordVisualTransformation() else VisualTransformation.None,
                textStyle = TextStyle(color = Color.White, fontSize = 14.sp, fontFamily = Inter, fontWeight = FontWeight.Medium),
                cursorBrush = SolidColor(Warna.Aksen), modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
