package com.quadrant.ui


import com.quadrant.core.time.Dates
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.Task
import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

/** Which bucket a task falls into when the matrix is flipped to a list. */
enum class TodoBucket(val title: String) { OVERDUE("From before"), TODAY("Today"), TOMORROW("Tomorrow"), WEEK("This week"), LATER("Later"), UNDATED("No date"), DONE("Done") }

fun todoBucket(task: Task, today: LocalDate = LocalDate.now()): TodoBucket {
    if (task.done) return TodoBucket.DONE
    val d = Dates.parseIso(task.dueDate) ?: return TodoBucket.UNDATED
    return when {
        d.isBefore(today) -> TodoBucket.OVERDUE
        d == today -> TodoBucket.TODAY
        d == today.plusDays(1) -> TodoBucket.TOMORROW
        d.isBefore(today.plusDays(7)) -> TodoBucket.WEEK
        else -> TodoBucket.LATER
    }
}

/**
 * The plain to do list the matrix flips into. It keeps its own to dos, by when they are due,
 * and none of them sit in a box of the matrix until the person places one there with
 * "Place in a box". Tapping a due date jumps to that day on the calendar.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TodoList(
    tasks: List<Task>,
    onToggle: (String) -> Unit,
    onEdit: (Task) -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    onDelay: (Task) -> Unit = {},
    /** Tasks just ticked: they stay in their own group while they fold away. */
    leaving: Leaving? = null,
    /** A new to do, typed into the line at the top. */
    onQuickAdd: (String) -> Unit = {},
    /** Moves a to do into one of the matrix's boxes (by quadrant id). */
    onPlace: (Task, String) -> Unit = { _, _ -> },
) {
    var draft by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf("") }
    val addLine: @Composable () -> Unit = {
        QField(
            value = draft, onValueChange = { draft = it }, placeholder = "Add a to do",
            imeAction = androidx.compose.ui.text.input.ImeAction.Done,
            onSubmit = { if (draft.isNotBlank()) { onQuickAdd(draft.trim()); draft = "" } },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        )
    }
    val today = LocalDate.now()
    val buckets = remember(tasks) {
        TodoBucket.entries.mapNotNull { b ->
            val inB = tasks.filter { todoBucket(if (it.done && leaving != null && it.id in leaving) it.copy(done = false) else it, today) == b }.sortedWith(compareBy({ it.dueDate.ifBlank { "9999" } }, { it.dueTime.ifBlank { "99:99" } }))
            if (inB.isEmpty()) null else b to inB
        }
    }
    // One column whether the list is empty or not, so the field keeps its focus (and the
    // keyboard stays up) when the first to do arrives.
    Column(Modifier.fillMaxSize()) {
    addLine()
    if (buckets.isEmpty()) {
            Column(modifier = Modifier.fillMaxWidth().padding(top = 50.dp, start = 24.dp, end = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Nothing to do", color = TextSecondary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Your to do list stays out of the matrix. Add things above, and place any of them in a box when you're ready.",
                    color = TextMuted, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
    } else {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
    ) {
        buckets.forEach { (bucket, list) ->
            item(key = "h-${bucket.name}") { Glide {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 10.dp, bottom = 6.dp, start = 4.dp)) {
                    Text(bucket.title, color = TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("${list.size}", color = TextMuted, fontSize = 12.sp)
                }
            } }
            items(list, key = { it.id }) { task ->
              androidx.compose.animation.AnimatedVisibility(
                visible = !task.done || leaving?.showing(task.id) != false,
                enter = androidx.compose.animation.EnterTransition.None,
                exit = androidx.compose.animation.shrinkVertically(motionTween(320)) + androidx.compose.animation.fadeOut(motionTween(220)),
                modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null),
              ) {
                val tint = taskTint(task.color, task.quadrant)
                var held by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
                Box {
                ItemMenu(held, { held = false }, com.quadrant.core.assist.Focus.token(task)) {
                    MenuRow(QIcons.Edit, "Edit") { held = false; editNext(); onEdit(task) }
                    MenuRow(QIcons.Check, if (task.done) "Mark not done" else "Mark done") { held = false; onToggle(task.id) }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .tourArrival(task.id)
                        .padding(vertical = 3.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Surface1)
                        .border(1.dp, BorderColor, RoundedCornerShape(14.dp))
                        // Its colour down the left edge, as the matrix's cards wear it (7.4.0).
                        .drawBehind { if (!task.done) drawRect(tint, size = androidx.compose.ui.geometry.Size(3.dp.toPx(), size.height)) }
                        .combinedClickable(onClick = { onEdit(task) }, onLongClick = {
                            haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                            held = true
                        })
                        .alpha(if (task.done) 0.55f else 1f)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    RoundCheck(checked = task.done, tint = tint, onToggle = { onToggle(task.id) }, size = 22)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            task.text, color = TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Medium,
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                            textDecoration = if (task.done) TextDecoration.LineThrough else null,
                        )
                        if (task.location.isNotBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                                Icon(QIcons.Place, contentDescription = "Place", tint = TextMuted, modifier = Modifier.size(12.dp))
                                Spacer(Modifier.width(3.dp))
                                Text(task.location, color = TextMuted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (!task.done) {
                            // Out of the matrix until placed: one tap puts it in a box.
                            var menu by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                            Box {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(top = 3.dp).clip(RoundedCornerShape(8.dp)).clickable { menu = true }.padding(vertical = 2.dp),
                                ) {
                                    Icon(QIcons.Matrix, contentDescription = null, tint = TextMuted, modifier = Modifier.size(12.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("Place in a box", color = TextMuted, fontSize = 11.5.sp)
                                }
                                QMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    Quadrant.entries.forEach { q ->
                                        QMenuItem(q.title, onClick = { menu = false; onPlace(task, q.id) }, sub = q.sub, leading = { Box(Modifier.size(9.dp).background(q.color(), CircleShape)) })
                                    }
                                }
                            }
                        }
                    }
                    if (!task.done && todoBucket(task, today) == TodoBucket.OVERDUE) {
                        // Overdue: the one-tap way out is to push it somewhere sensible.
                        Text(
                            "Delay", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Accent.copy(alpha = 0.14f))
                                .clickable { onDelay(task) }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    if (task.dueDate.isNotBlank()) {
                        val d = Dates.parseIso(task.dueDate)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Surface2)
                                .border(1.dp, BorderColor, RoundedCornerShape(999.dp))
                                .clickable(enabled = d != null) { d?.let(onOpenDay) }
                                .padding(horizontal = 9.dp, vertical = 5.dp),
                        ) {
                            Icon(QIcons.Event, contentDescription = "Open on the calendar", tint = TextSecondary, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(
                                (d?.let { Dates.monthDay(it) } ?: task.dueDate) + if (task.allDayNow) " · All day" else if (task.dueTime.isNotBlank()) " · ${Dates.time12(task.dueTime)}" else "",
                                color = TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
                }
              }
            }
        }
    }
    }
    }
}
