package id.racik.editor

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import id.racik.editor.data.Gudang
import id.racik.editor.editor.LayarEditor
import id.racik.editor.model.Proyek
import id.racik.editor.ui.AlurMassal
import id.racik.editor.ui.LayarBeranda
import id.racik.editor.ui.LayarGaleri
import id.racik.editor.ui.TemaRacik
import id.racik.editor.ui.Warna

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent { TemaRacik { Aplikasi() } }
    }
}

@Composable
private fun Aplikasi() {
    val ctx = LocalContext.current
    // "" = beranda, "+" = galeri untuk proyek baru, selain itu = id proyek di editor
    var layar by rememberSaveable { mutableStateOf("") }
    Box(Modifier.fillMaxSize().background(Warna.Latar).systemBarsPadding()) {
        when (layar) {
            "" -> LayarBeranda(
                onBaru = { layar = "+" },
                onBuka = { layar = it },
                onMassal = { id -> layar = "m:" + (id ?: "") },
            )
            "+" -> {
                BackHandler { layar = "" }
                LayarGaleri(
                    onTutup = { layar = "" },
                    onSelesai = { klip ->
                        val p = Proyek(nama = Gudang.namaBaru(), klip = klip)
                        Gudang.simpan(ctx, p)
                        layar = p.id
                    },
                )
            }
            else -> { if (layar.startsWith("m:")) {
                val idResep = layar.removePrefix("m:")
                val resep = remember(idResep) { if (idResep.isBlank()) null else Gudang.bacaResep(ctx, idResep) }
                AlurMassal(resep, onKeluar = { layar = "" })
            } else {
                val id = layar
                val p = remember(id) { Gudang.baca(ctx, id) }
                if (p == null) layar = "" else LayarEditor(p, onKeluar = { layar = "" })
            } }
        }
    }
}
