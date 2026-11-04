package io.github.fgomapper.ui.guide

import androidx.annotation.StringRes
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.ui.Heading
import io.github.fgomapper.ui.readableWidth
import io.github.fgomapper.overlay.KeycapBox

/** One row of the key tables: the keycaps as the overlay draws them, and what they do. */
private class KeyRow(val keys: List<String>, @StringRes val what: Int)

private class Topic(@StringRes val title: Int, @StringRes val body: Int? = null, val keys: List<KeyRow> = emptyList())

// shortcut: the key tables copy assets/keymaps/default.json by hand; generate them from the
// keymap if the defaults start changing often.
private val topics = listOf(
    Topic(R.string.mapper_guide_what, R.string.mapper_guide_what_body),
    Topic(R.string.mapper_guide_start, R.string.mapper_guide_start_body),
    Topic(R.string.mapper_guide_bubble, R.string.mapper_guide_bubble_body),
    Topic(
        R.string.mapper_guide_battle,
        keys = listOf(
            KeyRow(listOf("1 2 3", "4 5 6", "7 8 9"), R.string.mapper_guide_k_skills),
            KeyRow(listOf("⏎"), R.string.mapper_guide_k_attack),
            KeyRow(listOf("Z", "X", "C"), R.string.mapper_guide_k_target),
            KeyRow(listOf("Q", "W", "E"), R.string.mapper_guide_k_master),
            KeyRow(listOf("Tab"), R.string.mapper_guide_k_master_open),
            KeyRow(listOf("1", "2", "3"), R.string.mapper_guide_k_skill_target),
            KeyRow(listOf("⏎"), R.string.mapper_guide_k_skill_ok),
            KeyRow(listOf("1–5"), R.string.mapper_guide_k_cards),
            KeyRow(listOf("6", "7", "8"), R.string.mapper_guide_k_np),
            KeyRow(listOf("Esc"), R.string.mapper_guide_k_back_cards),
        ),
    ),
    Topic(
        R.string.mapper_guide_screens,
        keys = listOf(
            KeyRow(listOf("S"), R.string.mapper_guide_k_story),
            KeyRow(listOf("␣", "⏎"), R.string.mapper_guide_k_result),
            KeyRow(listOf("1", "2"), R.string.mapper_guide_k_quest),
            KeyRow(listOf("1", "2"), R.string.mapper_guide_k_support),
            KeyRow(listOf("⏎"), R.string.mapper_guide_k_party),
            KeyRow(listOf("←", "→"), R.string.mapper_guide_k_party_switch),
            KeyRow(listOf("1–7"), R.string.mapper_guide_k_menu_bar),
            KeyRow(listOf("1–4"), R.string.mapper_guide_k_menu_list),
            KeyRow(listOf("←", "→"), R.string.mapper_guide_k_support_setup),
            KeyRow(listOf("PgUp", "PgDn", "↑", "↓"), R.string.mapper_guide_k_game_options),
        ),
    ),
    Topic(
        R.string.mapper_guide_global,
        keys = listOf(
            KeyRow(listOf("␣"), R.string.mapper_guide_k_space),
            KeyRow(listOf("Esc"), R.string.mapper_guide_k_esc),
            KeyRow(listOf("⌫"), R.string.mapper_guide_k_close),
            KeyRow(listOf("M"), R.string.mapper_guide_k_menu),
            KeyRow(listOf("PgUp", "PgDn", "↑", "↓"), R.string.mapper_guide_k_scroll),
            KeyRow(listOf("←", "→"), R.string.mapper_guide_k_pan),
            KeyRow(listOf("F1"), R.string.mapper_guide_k_labels),
            KeyRow(listOf("F2"), R.string.mapper_guide_k_detection),
            KeyRow(listOf("F3"), R.string.mapper_guide_k_cursor),
            KeyRow(listOf("F9"), R.string.mapper_guide_k_record),
            KeyRow(listOf("ScrLk"), R.string.mapper_guide_k_pause),
        ),
    ),
    Topic(R.string.mapper_guide_edit, R.string.mapper_guide_edit_body),
    Topic(R.string.mapper_guide_record, R.string.mapper_guide_record_body),
    Topic(R.string.mapper_guide_trouble, R.string.mapper_guide_trouble_body),
    Topic(R.string.mapper_guide_safe, R.string.mapper_guide_safe_body),
)

/** Beginner help: what the app does, how to start, every default key, and fixes. */
@Composable
fun GuideScreen() {
    LazyColumn(
        Modifier.readableWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
    ) {
        item {
            Heading(
                stringResource(R.string.mapper_guide_title),
                subheading = { Text(stringResource(R.string.mapper_guide_intro), style = MaterialTheme.typography.bodyLarge) },
            )
        }
        items(topics) { TopicCard(it, startOpen = it === topics.first()) }
    }
}

@Composable
private fun TopicCard(topic: Topic, startOpen: Boolean) {
    var open by rememberSaveable { mutableStateOf(startOpen) }
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { open = !open }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(topic.title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Icon(if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, contentDescription = null)
            }
            if (open) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    topic.body?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium) }
                    topic.keys.forEach { row ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(Modifier.widthIn(min = 168.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                row.keys.forEach { KeycapBox(it) }
                            }
                            Text(stringResource(row.what), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        }
                    }
                    if (topic.keys.isNotEmpty()) {
                        Text(
                            stringResource(R.string.mapper_guide_keys_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
