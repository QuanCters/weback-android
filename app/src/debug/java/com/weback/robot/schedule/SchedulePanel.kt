package com.weback.robot.schedule

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import com.weback.robot.R

@Composable
private fun DayOfWeek.displayLabel() = stringArrayResource(R.array.schedule_weekdays)[value - 1]

@Composable
private fun Timing.label() = when (this) {
    is Countdown -> stringResource(R.string.schedule_countdown_label, minutes)
    is Weekly -> stringResource(R.string.schedule_weekly_label, day.displayLabel(), time)
}

private val displayTime = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss XXX").withZone(scheduleZone)

@Composable
internal fun SchedulePanel(schedules: SimulatorSchedules) {
    val state by schedules.state.collectAsState()
    if (!state.available) return
    var editing by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf<ScheduleRow?>(null) }
    var review by remember { mutableStateOf<Review?>(null) }
    var error by remember { mutableStateOf(false) }

    fun propose(action: Action, row: ScheduleRow?, timing: Timing? = null) {
        review = schedules.review(action, row, timing)
        if (review == null) error = true
        else {
            error = false
            editing = false
        }
    }

    Column {
        Text(stringResource(R.string.schedule_title))
        Text(stringResource(R.string.schedule_session, scheduleZone.id))
        state.notice?.let {
            Text(when (it) {
                Notice.VERIFIED -> stringResource(R.string.schedule_verified)
                Notice.AWAITING_READBACK -> stringResource(R.string.schedule_awaiting)
                Notice.CONFLICT -> stringResource(R.string.schedule_conflict)
                Notice.FAILED -> stringResource(R.string.schedule_failed)
                Notice.EXPIRED -> stringResource(R.string.schedule_expired)
            })
        }
        if (state.notice == Notice.CONFLICT) {
            TextButton(onClick = {
                schedules.refresh()
                error = false
            }) { Text(stringResource(R.string.schedule_refresh)) }
        }
        if (!editing && error) Text(stringResource(R.string.schedule_invalid))
        if (state.rows.isEmpty()) Text(stringResource(R.string.schedule_empty))
        for (row in state.rows) {
            Text(row.timing.label())
            Text(if (row.enabled) stringResource(R.string.schedule_enabled_time, displayTime.format(row.occurrence)) else stringResource(R.string.schedule_disabled))
            Row {
                TextButton(onClick = { target = row; editing = true; error = false }) { Text(stringResource(R.string.schedule_edit)) }
                TextButton(onClick = { propose(Action.TOGGLE, row) }) { Text(if (row.enabled) stringResource(R.string.schedule_disable) else stringResource(R.string.schedule_enable)) }
                TextButton(onClick = { propose(Action.DELETE, row) }) { Text(stringResource(R.string.schedule_delete)) }
            }
        }
        Button(onClick = { target = null; editing = true; error = false }) { Text(stringResource(R.string.schedule_add)) }
    }
    if (editing) ScheduleEditor(target?.timing, error, { editing = false; error = false }) {
        propose(if (target == null) Action.CREATE else Action.EDIT, target, it)
    }
    review?.let { token ->
        DisposableEffect(schedules, token) { onDispose { schedules.cancel(token) } }
        val verb = when (token.action) {
            Action.CREATE -> stringResource(R.string.schedule_create)
            Action.EDIT -> stringResource(R.string.schedule_edit)
            Action.DELETE -> stringResource(R.string.schedule_delete)
            Action.TOGGLE -> if (token.row.enabled) stringResource(R.string.schedule_enable) else stringResource(R.string.schedule_disable)
        }
        AlertDialog(onDismissRequest = { review = null },
            title = { Text(stringResource(R.string.schedule_review_title, verb)) },
            text = { Column {
                Text(token.row.timing.label())
                Text(if (token.row.enabled) stringResource(R.string.schedule_enabled) else stringResource(R.string.schedule_disabled))
                Text(stringResource(R.string.schedule_review_time, displayTime.format(token.row.occurrence), scheduleZone.id))
            } },
            confirmButton = { Button(onClick = { schedules.confirm(token); review = null }) { Text(stringResource(R.string.schedule_confirm)) } },
            dismissButton = { TextButton(onClick = { review = null }) { Text(stringResource(R.string.schedule_cancel)) } })
    }
}

@Composable
private fun ScheduleEditor(initial: Timing?, error: Boolean, cancel: () -> Unit, submit: (Timing?) -> Unit) {
    var countdown by remember { mutableStateOf(initial is Countdown) }
    var minutes by remember { mutableStateOf((initial as? Countdown)?.minutes?.toString() ?: "") }
    var day by remember { mutableStateOf((initial as? Weekly)?.day ?: DayOfWeek.MONDAY) }
    var time by remember { mutableStateOf((initial as? Weekly)?.time?.toString() ?: "09:00") }
    var choosingDay by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = cancel, title = { Text(stringResource(R.string.schedule_draft)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.schedule_instruction, scheduleZone.id))
                Row {
                    TextButton(onClick = { countdown = false }) { Text(stringResource(R.string.schedule_weekly)) }
                    TextButton(onClick = { countdown = true }) { Text(stringResource(R.string.schedule_countdown)) }
                }
                if (countdown) OutlinedTextField(minutes, { minutes = it }, label = { Text(stringResource(R.string.schedule_minutes)) }, singleLine = true)
                else {
                    TextButton(onClick = { choosingDay = true }) { Text(day.displayLabel()) }
                    DropdownMenu(choosingDay, { choosingDay = false }) {
                        DayOfWeek.values().forEach {
                            DropdownMenuItem(text = { Text(it.displayLabel()) }, onClick = { day = it; choosingDay = false })
                        }
                    }
                    OutlinedTextField(time, { time = it }, label = { Text(stringResource(R.string.schedule_time)) }, singleLine = true)
                }
                if (error) Text(stringResource(R.string.schedule_invalid))
            }
        },
        confirmButton = { Button(onClick = {
            val timing = if (countdown) minutes.toIntOrNull()?.let(::Countdown) else try {
                Weekly(day, LocalTime.parse(time, DateTimeFormatter.ofPattern("HH:mm")
                    .withResolverStyle(java.time.format.ResolverStyle.STRICT)))
            } catch (_: DateTimeParseException) { null }
            submit(timing)
        }) { Text(stringResource(R.string.schedule_review)) } },
        dismissButton = { TextButton(onClick = cancel) { Text(stringResource(R.string.schedule_cancel)) } })
}
