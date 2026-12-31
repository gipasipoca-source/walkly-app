package it.valori.walkly.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import it.valori.walkly.R
import it.valori.walkly.watch.FaceGallery

/** Quante watchface si aggiungono per volta: le anteprime si scaricano solo quando servono. */
const val GALLERY_STEP = 12

/** Le watchface da scaricare, con le anteprime. */
@Composable
fun GalleryScreen(
    all: List<FaceGallery.Entry>,
    group: FaceGallery.Group, onGroup: (FaceGallery.Group) -> Unit,
    count: Int, onMore: () -> Unit,
    /** null senza rete. */
    preview: suspend (FaceGallery.Entry) -> Bitmap?,
    onOpen: (FaceGallery.Entry) -> Unit, onLink: (String) -> Unit,
) {
    val list = all.filter { it.group == group }
    PadCard {
        Segments(
            listOf(
                FaceGallery.Group.SCENIC to str(R.string.gallery_scenic), FaceGallery.Group.RETRO to str(R.string.gallery_retro), FaceGallery.Group.MODERN to str(R.string.gallery_modern),
                FaceGallery.Group.GAMING to str(R.string.gallery_gaming), FaceGallery.Group.FITNESS to str(R.string.gallery_fitness),
            ),
            group, Modifier.padding(bottom = 18.dp), onGroup,
        )
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            FaceCards(list.take(count), preview, onOpen)
        }
        if (count < list.size) Btn(str(R.string.gallery_more), secondary = true, onClick = onMore)
    }
    PadCard {
        Note(str(R.string.gallery_note))
        Btn(str(R.string.gallery_author), secondary = true) { onLink("https://github.com/hassan-xsf/watchfaces") }
    }
}

/** Le anteprime, tre per riga. */
@Composable
internal fun FaceCards(list: List<FaceGallery.Entry>, preview: suspend (FaceGallery.Entry) -> Bitmap?, onOpen: (FaceGallery.Entry) -> Unit) {
    for (row in list.chunked(3)) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        for (e in row) key(e.key) { Card(e, preview, Modifier.weight(1f)) { onOpen(e) } }
        repeat(3 - row.size) { Box(Modifier.weight(1f)) }
    }
}

@Composable
private fun Card(e: FaceGallery.Entry, preview: suspend (FaceGallery.Entry) -> Bitmap?, modifier: Modifier, onClick: () -> Unit) {
    // Primo valore: ha finito; secondo: l'immagine.
    val loaded by produceState<Pair<Boolean, Bitmap?>>(false to null, e.key) { value = true to preview(e) }
    Column(modifier.press(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(0.7f).clip(RoundedCornerShape(22.dp)).background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            val image = loaded.second
            if (image != null) Image(image.asImageBitmap(), null, Modifier.fillMaxSize())
            else T(str(if (loaded.first) R.string.gallery_no_preview else R.string.reading), type(12.0), Color(0xFF9A9AA0), Modifier.padding(8.dp), align = TextAlign.Center)
        }
        T(e.label, type(13.0, FontWeight.SemiBold), colors.text, Modifier.padding(top = 6.dp), maxLines = 1, align = TextAlign.Center)
    }
}
