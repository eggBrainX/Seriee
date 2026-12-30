package com.seriee.app.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seriee.app.R
import com.seriee.app.data.MediaItem
import com.seriee.app.data.WatchEvent
import com.seriee.app.data.WrappedRank
import com.seriee.app.data.YearWrapped
import com.seriee.app.data.YearWrappedCalculator
import java.time.Month
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import kotlinx.coroutines.launch

/**
 * Yearly Wrapped recap section for Insights (issue #398): year picker,
 * headline tiles, top titles/genres, and image/text sharing. Retention
 * limits are stated under the card — history keeps at most 500 events /
 * 365 days, so older years may be partial.
 */
@Composable
fun WrappedCard(items: List<MediaItem>, history: List<WatchEvent>) {
    val p = LocalPalette.current
    val years = remember(history) { YearWrappedCalculator.availableYears(history) }
    var selectedYear by rememberSaveable { mutableIntStateOf(years.first()) }
    // History can shrink (clear) under a saved selection; fall back to the
    // newest offered year instead of showing a year the picker dropped,
    // and write the fallback back so a reappearing year cannot silently
    // re-select itself later.
    LaunchedEffect(years) {
        if (years.isNotEmpty() && selectedYear !in years) selectedYear = years.first()
    }
    val year = if (selectedYear in years) selectedYear else years.first()
    // Off-composition (hunt10 L7): heavy history walks must not run
    // on the main thread during composition.
    val (wrappedOrNull, wrappedPending) = rememberBackgroundComputed(
        "wrapped", listOf(items, history, year)
    ) { YearWrappedCalculator.calculate(items, history, year) }
    val wrapped = wrappedOrNull
    val context = LocalContext.current
    val shareTextChooserTitle = stringResource(R.string.wrapped_share_text)
    val scope = rememberCoroutineScope()
    val locale = LocalConfiguration.current.primaryLocale()
    val mono = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default

    SerieeSurface(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionHeader(
                title = stringResource(R.string.wrapped_title, year),
                subtitle = stringResource(R.string.wrapped_subtitle)
            )

            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                years.forEach { candidate ->
                    YearChip(
                        year = candidate,
                        selected = candidate == year,
                        onClick = { selectedYear = candidate }
                    )
                }
            }

            if (wrapped == null || wrappedPending && wrapped.isEmpty) {
                Text(
                    stringResource(R.string.fetch_loading),
                    fontFamily = mono,
                    fontSize = 13.sp,
                    color = p.muted
                )
            } else if (wrapped.isEmpty) {
                Text(
                    stringResource(R.string.wrapped_empty, year),
                    fontFamily = mono,
                    fontSize = 13.sp,
                    color = p.muted
                )
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WrappedTile(
                        stringResource(R.string.wrapped_stat_episodes),
                        wrapped.episodes.toString(),
                        Modifier.weight(1f)
                    )
                    WrappedTile(
                        stringResource(R.string.wrapped_stat_movies),
                        wrapped.movies.toString(),
                        Modifier.weight(1f)
                    )
                    WrappedTile(
                        stringResource(R.string.wrapped_stat_hours),
                        stringResource(
                            R.string.insights_hours_value,
                            String.format(locale, "%.1f", wrapped.estimatedMinutes / 60f)
                        ),
                        Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WrappedTile(
                        stringResource(R.string.wrapped_stat_streak),
                        stringResource(R.string.wrapped_days_value, wrapped.longestStreakDays),
                        Modifier.weight(1f)
                    )
                    WrappedTile(
                        stringResource(R.string.wrapped_stat_active_days),
                        wrapped.activeDays.toString(),
                        Modifier.weight(1f)
                    )
                    WrappedTile(
                        stringResource(R.string.wrapped_stat_completed),
                        wrapped.completedTitles.toString(),
                        Modifier.weight(1f)
                    )
                }

                if (wrapped.busiestMonth in 1..12) {
                    val monthName = Month.of(wrapped.busiestMonth)
                        .getDisplayName(TextStyle.FULL, locale)
                    val dayLabel = wrapped.busiestDay?.format(
                        DateTimeFormatter.ofPattern("d MMM", locale)
                    )
                    Text(
                        if (dayLabel != null) {
                            stringResource(
                                R.string.wrapped_busiest,
                                monthName,
                                wrapped.busiestMonthWatches,
                                dayLabel,
                                wrapped.busiestDayWatches
                            )
                        } else {
                            stringResource(
                                R.string.wrapped_busiest_month_only,
                                monthName,
                                wrapped.busiestMonthWatches
                            )
                        },
                        fontFamily = mono,
                        fontSize = 13.sp,
                        color = p.text
                    )
                }
                if (wrapped.ratedTitles > 0) {
                    Text(
                        stringResource(
                            R.string.wrapped_average_rating,
                            String.format(locale, "%.1f", wrapped.averageRating),
                            wrapped.ratedTitles
                        ),
                        fontFamily = mono,
                        fontSize = 13.sp,
                        color = p.text
                    )
                }

                if (wrapped.topTitles.isNotEmpty()) {
                    WrappedRankList(
                        title = stringResource(R.string.wrapped_top_titles),
                        ranks = wrapped.topTitles
                    )
                }
                if (wrapped.topGenres.isNotEmpty()) {
                    WrappedRankList(
                        title = stringResource(R.string.wrapped_top_genres),
                        ranks = wrapped.topGenres
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            scope.launch {
                                shareWrappedCard(
                                    context,
                                    wrapped,
                                    WrappedCardColors(
                                        background = p.bg.toArgb(),
                                        accent = p.primary.toArgb(),
                                        text = p.text.toArgb(),
                                        muted = p.muted.toArgb()
                                    )
                                )
                            }
                        }
                    ) {
                        Text(stringResource(R.string.wrapped_share_image), fontSize = 13.sp)
                    }
                    TextButton(
                        onClick = {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, wrappedShareText(context, wrapped))
                            }
                            context.startActivity(
                                com.seriee.app.shareChooser(
                                    intent,
                                    shareTextChooserTitle
                                )
                            )
                        }
                    ) {
                        Text(stringResource(R.string.wrapped_share_text), fontSize = 13.sp)
                    }
                }
            }

            Text(
                stringResource(R.string.wrapped_retention_note),
                fontFamily = mono,
                fontSize = 11.sp,
                color = p.muted
            )
        }
    }
}

@Composable
private fun YearChip(year: Int, selected: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(999.dp)
    val description = stringResource(R.string.wrapped_year_chip, year)
    Box(
        Modifier
            .heightIn(min = 48.dp)
            .themedSurface(shape, if (selected) p.primary else p.chip)
            // Hunt4 H: semantics must merge INTO the clickable node;
            // after clickable it was a separate node and TalkBack
            // never heard the selected state on the radio button.
            .semantics(mergeDescendants = true) {
                this.selected = selected
                contentDescription = description
            }
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            year.toString(),
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = if (selected) p.onPrimary else p.text
        )
    }
}

@Composable
private fun WrappedTile(label: String, value: String, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val mono = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default
    Column(
        modifier
            .themedSurface(
                RoundedCornerShape(12.dp),
                if (p.isGlass) p.chip.copy(alpha = 0.55f) else p.chip
            )
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(
            label,
            fontFamily = mono,
            fontSize = 10.sp,
            color = p.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            value,
            fontFamily = mono,
            fontSize = 18.sp,
            fontWeight = FontWeight.ExtraBold,
            color = p.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun WrappedRankList(title: String, ranks: List<WrappedRank>) {
    val p = LocalPalette.current
    val mono = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            title,
            fontFamily = mono,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = p.muted
        )
        ranks.forEachIndexed { index, rank ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${index + 1}.",
                    fontFamily = mono,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.muted
                )
                Text(
                    rank.label,
                    fontFamily = mono,
                    fontSize = 13.sp,
                    color = p.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    stringResource(R.string.wrapped_watches_value, rank.watches),
                    fontFamily = mono,
                    fontSize = 12.sp,
                    color = p.muted
                )
            }
        }
    }
}
