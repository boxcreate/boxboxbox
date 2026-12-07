package com.f1tracker.ui.redesign.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1tracker.data.models.GitHubRelease
import com.f1tracker.ui.design.BoxShapes
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.paddock.ButtonShape
import com.f1tracker.ui.design.paddock.CardButton
import com.f1tracker.ui.design.paddock.CardRadius
import com.f1tracker.ui.design.paddock.FitWidth
import com.f1tracker.ui.design.paddock.cardDisplayTitle
import com.f1tracker.util.WaitReason
import kotlinx.coroutines.launch
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Where the update stands while its sheet is open. */
internal sealed interface UpdateProgress {
    /** Not started: the sheet offers the update. */
    object Ready : UpdateProgress

    /** Nothing has arrived yet, for [reason]. */
    data class Waiting(val reason: WaitReason) : UpdateProgress

    /** The package is downloading; [percent] runs from 0 to 100. */
    data class Downloading(val percent: Int) : UpdateProgress

    /** The package is downloaded; the sheet offers to open the installer. */
    object ReadyToInstall : UpdateProgress

    /** The download failed; the sheet offers to try again. */
    object Failed : UpdateProgress
}

/**
 * The update offer as a bottom sheet: one card extending from a brand panel (the stacked wordmark
 * and the new version number on pink), then the version and release date, the release notes, and
 * the actions. While the package downloads the sheet cannot be swiped away; the update button
 * becomes a progress bar, with a cancel button. Once the package is downloaded the sheet offers to
 * install it, so a closed installer can be opened again.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UpdateSheet(
    release: GitHubRelease,
    sizeBytes: Long,
    progress: UpdateProgress,
    onUpdate: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = BoxTheme.colors
    val downloading by rememberUpdatedState(progress.isActive)
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden || !downloading },
    )
    val scope = rememberCoroutineScope()
    val close: () -> Unit = {
        scope.launch { sheetState.hide() }.invokeOnCompletion { if (!sheetState.isVisible) onDismiss() }
    }
    ModalBottomSheet(
        onDismissRequest = { if (!downloading) onDismiss() },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = CardRadius, topEnd = CardRadius),
        containerColor = colors.card,
        contentColor = colors.text,
        tonalElevation = 0.dp,
        scrimColor = colors.ground.copy(alpha = 0.6f),
        dragHandle = null,
    ) {
        UpdateSheetContent(
            release = release,
            sizeBytes = sizeBytes,
            progress = progress,
            onUpdate = onUpdate,
            onLater = close,
            onCancel = onCancel,
        )
    }
}

/** True while the download is queued, paused or running. */
private val UpdateProgress.isActive: Boolean
    get() = this is UpdateProgress.Downloading || this is UpdateProgress.Waiting

@Composable
private fun UpdateSheetContent(
    release: GitHubRelease,
    sizeBytes: Long,
    progress: UpdateProgress,
    onUpdate: () -> Unit,
    onLater: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val version = remember(release.tagName) { release.tagName.removePrefix("v").trim() }
    val notes = remember(release.body) { releaseNotes(release.body) }
    val facts = remember(release.publishedAt, sizeBytes) {
        listOfNotNull(releaseDate(release.publishedAt), downloadSize(sizeBytes)).joinToString(", ")
    }
    val scroll = rememberScrollState()
    // The panel, version and notes scroll; the actions and the line under them stay pinned to the
    // bottom of the sheet, so the update button is in view however long the notes are.
    Column(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(scroll)
                .padding(bottom = 20.dp),
        ) {
            BrandPanel(version)
            Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 18.dp)) {
                Text(
                    text = "UPDATE AVAILABLE",
                    style = cardDisplayTitle(),
                    color = colors.text,
                    maxLines = 1,
                    modifier = Modifier.semantics { heading() },
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (facts.isEmpty()) "Version $version is ready to install." else "Version $version is ready to install. $facts.",
                    style = type.label,
                    color = colors.textSoft,
                )
            }
            if (notes.isNotEmpty()) {
                Box(
                    Modifier
                        .padding(top = 22.dp)
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.divider),
                )
                Text(
                    text = "What's new",
                    style = type.cardTitle,
                    color = colors.text,
                    modifier = Modifier
                        .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 10.dp)
                        .semantics { heading() },
                )
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    notes.forEach { note -> NoteLine(note) }
                }
            }
        }
        // A hairline marks the edge of the notes while more of them lie below.
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(if (scroll.canScrollForward) colors.divider else colors.card),
        )
        UpdateActions(
            progress = progress,
            onUpdate = onUpdate,
            onLater = onLater,
            onCancel = onCancel,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
        )
        Text(
            text = progressNote(progress),
            style = type.caption,
            color = if (progress is UpdateProgress.Failed || progress is UpdateProgress.Waiting) colors.textSoft else colors.text2,
            modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 20.dp),
        )
    }
}

/** The photograph of the sheet: the stacked wordmark and the version number in black on pink. */
@Composable
private fun BrandPanel(version: String) {
    val colors = BoxTheme.colors
    val ink = colors.onPink
    val wordmark = BoxTheme.type.wordmark.copy(fontSize = 30.sp, lineHeight = 32.sp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(BrandPanelHeight)
            .background(colors.pink)
            .clearAndSetSemantics { contentDescription = "BOX BOX BOX version $version" },
    ) {
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = 10.dp)
                .size(width = 40.dp, height = 4.dp)
                .clip(BoxShapes.pill)
                .background(ink.copy(alpha = 0.3f)),
        )
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 18.dp, end = 18.dp, top = 26.dp, bottom = 18.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = "BOX", style = wordmark, color = ink, maxLines = 1, softWrap = false)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(text = "BOX", style = wordmark, color = ink, maxLines = 1, softWrap = false)
                    Text(text = "·", style = wordmark, color = ink, maxLines = 1, softWrap = false)
                }
                Text(text = "BOX", style = wordmark, color = ink, maxLines = 1, softWrap = false)
            }
            Spacer(Modifier.width(16.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.BottomEnd) {
                FitWidth {
                    Text(
                        text = version,
                        style = BoxTheme.type.displayLarge.copy(fontSize = 88.sp, lineHeight = 84.sp),
                        color = ink,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

/** One line of the release notes: a heading, a bullet row, or a plain paragraph. */
@Composable
private fun NoteLine(note: ReleaseNote) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    when (note.kind) {
        NoteKind.Heading -> Text(
            text = note.text,
            style = type.labelStrong,
            color = colors.text2,
            modifier = Modifier.padding(top = 6.dp),
        )
        NoteKind.Paragraph -> Text(text = note.text, style = type.body, color = colors.textSoft)
        NoteKind.Bullet -> Row {
            Box(
                Modifier
                    .padding(top = 8.dp, end = 12.dp)
                    .size(6.dp)
                    .clip(BoxShapes.pill)
                    .background(colors.pink),
            )
            Text(text = note.text, style = type.body, color = colors.textSoft, modifier = Modifier.weight(1f))
        }
    }
}

/** Later and Update side by side; while downloading, a progress bar and a cancel button. */
@Composable
private fun UpdateActions(
    progress: UpdateProgress,
    onUpdate: () -> Unit,
    onLater: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (progress.isActive) {
            DownloadBar(progress, Modifier.weight(1f))
            CardButton(text = "Cancel", onClick = onCancel, primary = false, modifier = Modifier.width(112.dp))
        } else {
            CardButton(text = "Later", onClick = onLater, primary = false, modifier = Modifier.weight(1f))
            CardButton(
                text = when (progress) {
                    UpdateProgress.Failed -> "Try again"
                    UpdateProgress.ReadyToInstall -> "Install"
                    else -> "Update"
                },
                onClick = onUpdate,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * The update button while the download is under way: it fills with the progress, or names what
 * the phone is waiting for when the system holds the download.
 */
@Composable
private fun DownloadBar(progress: UpdateProgress, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    val percent = (progress as? UpdateProgress.Downloading)?.percent?.coerceIn(0, 100)
    val label = when (progress) {
        is UpdateProgress.Waiting -> waitLabel(progress.reason)
        else -> "Downloading"
    }
    Box(
        modifier = modifier
            .height(52.dp)
            .clip(ButtonShape)
            .background(colors.raised)
            .clearAndSetSemantics {
                contentDescription = if (percent != null) "Downloading update, $percent percent" else label
            },
    ) {
        if (percent != null) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(percent / 100f)
                    .background(colors.pink.copy(alpha = 0.32f)),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = BoxTheme.type.button.copy(fontSize = 16.sp),
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (percent != null) {
                Text(
                    text = "$percent%",
                    style = BoxTheme.type.timing.copy(fontSize = 16.sp),
                    color = colors.text,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/** The short label of the download bar before any bytes arrive. */
private fun waitLabel(reason: WaitReason): String = when (reason) {
    WaitReason.Connecting -> "Connecting"
    WaitReason.Retrying -> "Retrying"
}

/** The line under the actions: what happens next, or why the download is waiting. */
private fun progressNote(progress: UpdateProgress): String = when (progress) {
    is UpdateProgress.Failed -> "The download did not finish. Check the connection and try again."
    is UpdateProgress.Downloading -> "Android asks you to confirm the install when the download finishes. Your data is kept."
    is UpdateProgress.Waiting -> when (progress.reason) {
        WaitReason.Connecting -> "Waiting for GitHub to start sending the file. On some networks this takes up to a minute."
        WaitReason.Retrying -> "The connection dropped. The download starts again in a moment."
    }
    UpdateProgress.ReadyToInstall -> "The update is downloaded. Android asks you to confirm the install. Your data is kept."
    UpdateProgress.Ready -> "Android asks you to confirm the install. Your data is kept."
}

/** Height of the brand panel at the top of the sheet. */
private val BrandPanelHeight = 164.dp

/** How a line of release notes is shown. */
internal enum class NoteKind { Heading, Bullet, Paragraph }

/** A line of release notes after the markdown has been removed. */
internal data class ReleaseNote(val text: String, val kind: NoteKind)

/** A list item marker: "-", "*", "+" or "•", or a number with a full stop or bracket. */
private val ListMarker = Regex("""^([-*+•]|\d+[.)])\s+""")

/**
 * Turns a release body written in markdown into plain lines: headings, list items as bullet rows,
 * and other lines as paragraphs. Emphasis, code marks and link targets are removed, and a heading
 * that only repeats "What's new" is dropped because the sheet already says it.
 */
internal fun releaseNotes(body: String): List<ReleaseNote> {
    val notes = body.lines().mapNotNull { raw ->
        val line = raw.trim()
        if (line.isEmpty() || line.all { it == '-' || it == '*' || it == '_' }) return@mapNotNull null
        val kind = when {
            line.startsWith("#") -> NoteKind.Heading
            ListMarker.containsMatchIn(line) -> NoteKind.Bullet
            else -> NoteKind.Paragraph
        }
        val unmarked = when (kind) {
            NoteKind.Heading -> line.trimStart('#')
            NoteKind.Bullet -> line.replaceFirst(ListMarker, "")
            NoteKind.Paragraph -> line
        }
        val text = unmarked
            .replace(Regex("""\[([^\]]+)]\([^)]*\)"""), "$1")
            .replace("**", "")
            .replace("__", "")
            .replace("`", "")
            .trim()
        when {
            text.isEmpty() -> null
            kind == NoteKind.Heading && text.trimEnd(':').equals("what's new", ignoreCase = true) -> null
            else -> ReleaseNote(text = if (kind == NoteKind.Heading) text.trimEnd(':') else text, kind = kind)
        }
    }
    // A heading with nothing after it says nothing.
    return notes.filterIndexed { index, note ->
        note.kind != NoteKind.Heading || notes.getOrNull(index + 1)?.let { it.kind != NoteKind.Heading } == true
    }
}

/** "Released on 7 December 2026", or null when the date is unknown. */
private fun releaseDate(publishedAt: String): String? = runCatching {
    val date = OffsetDateTime.parse(publishedAt).toLocalDate()
    "Released on " + date.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH))
}.getOrNull()

/** "23.4 MB download", or null when the size is unknown. */
private fun downloadSize(bytes: Long): String? =
    if (bytes <= 0) null else String.format(Locale.ENGLISH, "%.1f\u00A0MB download", bytes / 1_000_000.0)
