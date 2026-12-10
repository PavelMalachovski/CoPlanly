package com.coparently.app.presentation.event

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.coparently.app.domain.usecase.RecurrenceRule
import com.coparently.app.domain.usecase.RecurrenceRule.Frequency
import com.coparently.app.presentation.theme.Spacing
import com.coparently.app.resources.Res
import com.coparently.app.resources.event_form_cancel
import com.coparently.app.resources.event_repeat_count
import com.coparently.app.resources.event_repeat_custom_title
import com.coparently.app.resources.event_repeat_daily
import com.coparently.app.resources.event_repeat_done
import com.coparently.app.resources.event_repeat_ends
import com.coparently.app.resources.event_repeat_ends_after
import com.coparently.app.resources.event_repeat_ends_never
import com.coparently.app.resources.event_repeat_every
import com.coparently.app.resources.event_repeat_every_days
import com.coparently.app.resources.event_repeat_every_months
import com.coparently.app.resources.event_repeat_every_weeks
import com.coparently.app.resources.event_repeat_monthly
import com.coparently.app.resources.event_repeat_monthly_same_day
import com.coparently.app.resources.event_repeat_nth_1
import com.coparently.app.resources.event_repeat_nth_2
import com.coparently.app.resources.event_repeat_nth_3
import com.coparently.app.resources.event_repeat_nth_4
import com.coparently.app.resources.event_repeat_nth_last
import com.coparently.app.resources.event_repeat_on_days
import com.coparently.app.resources.event_repeat_times_label
import com.coparently.app.resources.event_repeat_unit_days
import com.coparently.app.resources.event_repeat_unit_months
import com.coparently.app.resources.event_repeat_unit_weeks
import com.coparently.app.resources.event_repeat_weekly
import com.coparently.app.utils.readerName
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The value the Repeat row's list offers for "Custom…", which opens [CustomRepeatDialog]. */
internal const val CUSTOM_REPEAT = "custom"

/**
 * One line for a custom [rule] starting on [start], as the Repeat row shows it: "Every 2 weeks ·
 * Tue, Thu · 10 times". Parts joined by a middle dot, so no language has to agree a sentence.
 */
@Composable
internal fun recurrenceRuleText(rule: RecurrenceRule, start: LocalDate): String {
    val every = everyText(rule)
    val on = when {
        rule.frequency == Frequency.WEEKLY && rule.weekdays.isNotEmpty() ->
            rule.weekdays.sortedBy { it.isoDayNumber }.joinToString(", ") { it.readerName(SHORT_DAY) }
        rule.frequency == Frequency.MONTHLY && rule.ordinal != null ->
            stringResource(nthResource(rule.ordinal ?: 1), rule.weekdays.single().readerName(FULL_DAY))
        rule.frequency == Frequency.MONTHLY -> stringResource(
            Res.string.event_repeat_monthly_same_day,
            start.day.toString()
        )
        else -> null
    }
    val times = rule.count?.let { pluralStringResource(Res.plurals.event_repeat_count, it, it) }
    return listOfNotNull(every, on, times).joinToString(" · ")
}

/** "Weekly", or "Every 2 weeks": the rule's frequency and interval. */
@Composable
private fun everyText(rule: RecurrenceRule): String = when (rule.frequency) {
    Frequency.DAILY -> if (rule.interval == 1) {
        stringResource(Res.string.event_repeat_daily)
    } else {
        pluralStringResource(Res.plurals.event_repeat_every_days, rule.interval, rule.interval)
    }
    Frequency.WEEKLY -> if (rule.interval == 1) {
        stringResource(Res.string.event_repeat_weekly)
    } else {
        pluralStringResource(Res.plurals.event_repeat_every_weeks, rule.interval, rule.interval)
    }
    Frequency.MONTHLY -> if (rule.interval == 1) {
        stringResource(Res.string.event_repeat_monthly)
    } else {
        pluralStringResource(Res.plurals.event_repeat_every_months, rule.interval, rule.interval)
    }
}

/**
 * Builds a custom recurrence for an event starting on [start] (owner, 9 December 2026): every N
 * days, weeks or months, the weekdays of a week, the start's day of the month or its weekday's place
 * in the month ("the second Saturday", "the last Friday"), and an end after N times. A Compose
 * dialog on both platforms, since it carries content (design refresh item 1). An end date is the
 * form's own "Repeat until" row; a count clears it, since a calendar may hold one or the other.
 *
 * @param initial The rule to edit, or null for a new one (weekly, on the start's weekday).
 * @param onDone Called with the rule built.
 */
// One dialog, one column of choices that each read the others: split, it would pass the same eight
// pieces of state between its halves.
@Suppress("LongMethod", "CyclomaticComplexMethod")
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CustomRepeatDialog(
    start: LocalDate,
    initial: RecurrenceRule?,
    onDismiss: () -> Unit,
    onDone: (RecurrenceRule) -> Unit
) {
    var frequency by rememberSaveable { mutableStateOf(initial?.frequency ?: Frequency.WEEKLY) }
    var intervalText by rememberSaveable { mutableStateOf((initial?.interval ?: 1).toString()) }
    var weekdays by rememberSaveable {
        mutableStateOf(
            (initial?.weekdays?.takeIf { initial.frequency == Frequency.WEEKLY && it.isNotEmpty() })
                .orEmpty()
                .ifEmpty { setOf(start.dayOfWeek) }
                .map { it.isoDayNumber }
                .toSet()
        )
    }
    // 0: the start's day of the month; otherwise the ordinal of its weekday (-1 the last).
    var monthlyOrdinal by rememberSaveable { mutableStateOf(initial?.ordinal ?: 0) }
    var countText by rememberSaveable { mutableStateOf(initial?.count?.toString().orEmpty()) }
    var endsAfter by rememberSaveable { mutableStateOf(initial?.count != null) }

    val interval = intervalText.toIntOrNull()?.takeIf { it in 1..RecurrenceRule.MAX_INTERVAL }
    val count = countText.toIntOrNull()?.takeIf { it in 1..RecurrenceRule.MAX_COUNT }
    val rule = interval?.let {
        runCatching {
            RecurrenceRule(
                frequency = frequency,
                interval = it,
                weekdays = when {
                    frequency == Frequency.WEEKLY -> weekdays.map { DayOfWeek(it) }.toSet()
                    frequency == Frequency.MONTHLY && monthlyOrdinal != 0 -> setOf(start.dayOfWeek)
                    else -> emptySet()
                },
                ordinal = monthlyOrdinal.takeIf { frequency == Frequency.MONTHLY && it != 0 },
                count = if (endsAfter) count ?: return@runCatching null else null
            )
        }.getOrNull()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.event_repeat_custom_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.M)
            ) {
                OutlinedTextField(
                    value = intervalText,
                    onValueChange = { typed -> intervalText = typed.filter(Char::isDigit).take(INTERVAL_DIGITS) },
                    label = { Text(stringResource(Res.string.event_repeat_every)) },
                    singleLine = true,
                    isError = interval == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.width(INTERVAL_FIELD_WIDTH)
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.S)) {
                    listOf(
                        Frequency.DAILY to Res.string.event_repeat_unit_days,
                        Frequency.WEEKLY to Res.string.event_repeat_unit_weeks,
                        Frequency.MONTHLY to Res.string.event_repeat_unit_months
                    ).forEach { (value, label) ->
                        FilterChip(
                            selected = frequency == value,
                            onClick = { frequency = value },
                            label = { Text(stringResource(label)) }
                        )
                    }
                }
                when (frequency) {
                    Frequency.WEEKLY -> {
                        SectionHeading(Res.string.event_repeat_on_days)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.XS)) {
                            DayOfWeek.entries.forEach { day ->
                                val picked = day.isoDayNumber in weekdays
                                FilterChip(
                                    selected = picked,
                                    onClick = {
                                        // Never none: a week with no day would repeat nothing.
                                        weekdays = if (picked && weekdays.size > 1) {
                                            weekdays - day.isoDayNumber
                                        } else {
                                            weekdays + day.isoDayNumber
                                        }
                                    },
                                    label = { Text(day.readerName(SHORT_DAY)) }
                                )
                            }
                        }
                    }
                    Frequency.MONTHLY -> {
                        val nth = RecurrenceRule.ordinalOf(start)
                        val dayName = start.dayOfWeek.readerName(FULL_DAY)
                        val choices = buildList {
                            add(0 to stringResource(Res.string.event_repeat_monthly_same_day, start.day.toString()))
                            if (nth != -1) add(nth to stringResource(nthResource(nth), dayName))
                            if (RecurrenceRule.isLastOfMonth(start)) add(-1 to stringResource(nthResource(-1), dayName))
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(Spacing.XS)) {
                            choices.forEach { (value, label) ->
                                FilterChip(
                                    selected = monthlyOrdinal == value,
                                    onClick = { monthlyOrdinal = value },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                    Frequency.DAILY -> Unit
                }
                SectionHeading(Res.string.event_repeat_ends)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.S)) {
                    FilterChip(
                        selected = !endsAfter,
                        onClick = { endsAfter = false },
                        label = { Text(stringResource(Res.string.event_repeat_ends_never)) }
                    )
                    FilterChip(
                        selected = endsAfter,
                        onClick = { endsAfter = true },
                        label = { Text(stringResource(Res.string.event_repeat_ends_after)) }
                    )
                }
                if (endsAfter) {
                    OutlinedTextField(
                        value = countText,
                        onValueChange = { typed -> countText = typed.filter(Char::isDigit).take(COUNT_DIGITS) },
                        label = { Text(stringResource(Res.string.event_repeat_times_label)) },
                        singleLine = true,
                        isError = count == null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.width(INTERVAL_FIELD_WIDTH)
                    )
                }
                rule?.let {
                    Text(
                        text = recurrenceRuleText(it, start),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { rule?.let(onDone) }, enabled = rule != null) {
                Text(stringResource(Res.string.event_repeat_done))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.event_form_cancel)) }
        }
    )
}

@Composable
private fun SectionHeading(text: StringResource) {
    Text(
        text = stringResource(text),
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.semantics { heading() }
    )
}

/** The string naming [ordinal]'s weekday of the month: 1–4, or -1 for the last. */
@Suppress("MagicNumber") // the ordinals themselves
private fun nthResource(ordinal: Int): StringResource = when (ordinal) {
    1 -> Res.string.event_repeat_nth_1
    2 -> Res.string.event_repeat_nth_2
    3 -> Res.string.event_repeat_nth_3
    4 -> Res.string.event_repeat_nth_4
    else -> Res.string.event_repeat_nth_last
}

/** The digits an interval (up to 99) and a count (up to 999) may have. */
private const val INTERVAL_DIGITS = 2
private const val COUNT_DIGITS = 3

private const val SHORT_DAY = "EEE"
private const val FULL_DAY = "EEEE"
private val INTERVAL_FIELD_WIDTH = 120.dp
