package com.seriee.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.seriee.app.R
import com.seriee.app.data.MediaItem
import com.seriee.app.data.MetadataRepository
import com.seriee.app.data.MetadataResult
import kotlinx.coroutines.launch

/**
 * F5: Discover new anime from AniList — Trending now or this season's
 * popular titles — and add them straight to the library.
 */
@Composable
fun DiscoverScreen(
    list: List<MediaItem>,
    padding: PaddingValues,
    onAddFromMetadata: (MetadataResult) -> Unit
) {
    val p = LocalPalette.current
    val repo = remember { MetadataRepository() }
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(0) } // 0 = Trending, 1 = this season
    var results by remember { mutableStateOf<List<MetadataResult>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    fun load() {
        loading = true
        failed = false
        scope.launch {
            val res = if (mode == 0) repo.discoverTrending() else repo.discoverSeasonal()
            res.onSuccess { results = it }.onFailure { failed = true }
            loading = false
        }
    }

    LaunchedEffect(mode) { load() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().rubberBandOverscroll(),
        contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        item {
            Text(
                stringResource(R.string.nav_discover),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = p.text,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    label = stringResource(R.string.discover_trending),
                    selected = mode == 0,
                    onClick = { mode = 0 }
                )
                FilterChip(
                    label = stringResource(R.string.discover_this_season),
                    selected = mode == 1,
                    onClick = { mode = 1 }
                )
            }
        }
        if (loading) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                    horizontalArrangement = Arrangement.Center
                ) { CircularProgressIndicator() }
            }
        } else if (failed) {
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text(
                        stringResource(R.string.discover_load_failed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = p.text
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { load() }) {
                        Text(stringResource(R.string.discover_retry), color = p.text)
                    }
                }
            }
        }
        items(results, key = { "disc-${it.source}-${it.sourceId}" }) { r ->
            val alreadyAdded = list.any { it.source == r.source && it.sourceId == r.sourceId && r.sourceId.isNotBlank() }
            Row(
                modifier = Modifier
                    .animateItem(
                        fadeInSpec = MotionTokens.standard(),
                        placementSpec = SerieeMotion.PlacementSpring,
                        fadeOutSpec = MotionTokens.exit()
                    )
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Poster(r.posterUrl, Modifier.size(width = 42.dp, height = 62.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        r.title,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = p.text
                    )
                    val meta = listOfNotNull(
                        r.year.takeIf { it.isNotBlank() },
                        r.tags.take(3).joinToString(", ").takeIf { it.isNotBlank() }
                    ).joinToString(" • ")
                    if (meta.isNotBlank()) {
                        Text(meta, style = MaterialTheme.typography.bodySmall, color = p.muted)
                    }
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { onAddFromMetadata(r) },
                    enabled = !alreadyAdded
                ) {
                    Text(
                        stringResource(
                            if (alreadyAdded) R.string.discover_already_added else R.string.discover_add
                        ),
                        color = if (alreadyAdded) p.muted else p.onAccent
                    )
                }
            }
        }
        item { Spacer(Modifier.height(72.dp)) }
    }
}
