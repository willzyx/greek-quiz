package gr.words.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import gr.words.app.R
import gr.words.app.data.Word
import gr.words.app.quiz.QuizEngine
import gr.words.app.tts.Speaker

@Composable
fun QuizScreen(vm: QuizViewModel, onInstallVoice: () -> Unit) {
    val state = vm.state

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (vm.speaker.status) {
                    Speaker.Status.MISSING_VOICE -> VoiceBanner(
                        stringResource(R.string.voice_missing),
                        stringResource(R.string.voice_install),
                        onInstallVoice,
                    )
                    Speaker.Status.NO_ENGINE -> VoiceBanner(
                        stringResource(R.string.engine_missing),
                        stringResource(R.string.open_settings),
                        onInstallVoice,
                    )
                    else -> Unit
                }

                when (state) {
                    is QuizState -> WordContent(state, vm)
                    is SentenceState -> SentenceContent(state, vm)
                }
            }

            Spacer(Modifier.height(12.dp))
            val (label, enabled) = when (state) {
                is QuizState -> (if (state.checked) R.string.next else R.string.check) to
                    (state.checked || state.selected != null)
                is SentenceState -> R.string.next to state.done
            }
            Button(
                onClick = { if (state is QuizState && !state.checked) vm.check() else vm.next() },
                enabled = enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                shape = RoundedCornerShape(16.dp),
            ) {
                Text(stringResource(label), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun ColumnScope.WordContent(state: QuizState, vm: QuizViewModel) {
    val q = state.question
    val greekOptions = q.kind == QuizEngine.Kind.RU_EL

    Prompt(q, state.checked, onSpeak = { vm.speakPrompt() })

    q.options.forEachIndexed { i, word ->
        OptionCard(
            title = if (greekOptions) word.el else word.ru,
            subtitle = (if (greekOptions) word.ru else word.el).takeIf { state.checked },
            role = when {
                state.checked && i == q.answerIndex -> Role.RIGHT
                state.checked && i == state.selected -> Role.WRONG
                !state.checked && i == state.selected -> Role.SELECTED
                else -> Role.NORMAL
            },
            focused = state.checked && i == state.focused,
            onClick = { vm.tapOption(i) },
        )
    }

    AnimatedVisibility(visible = state.focusedWord != null) {
        state.focusedWord?.let { word ->
            ExamplePanel(
                word = word,
                showTranslation = state.checked,
                onSpeakWord = { vm.speakWord() },
                onSpeakExample = { vm.speakExample() },
            )
        }
    }
}

/** The Russian word; the Greek word with a speaker button; or only a big speaker button, the word shown after Check. */
@Composable
private fun Prompt(q: QuizEngine.Question, checked: Boolean, onSpeak: () -> Unit) {
    val modifier = Modifier
        .fillMaxWidth()
        .padding(top = 28.dp, bottom = 20.dp)
    val listenAgain = stringResource(R.string.listen_again)
    when (q.kind) {
        QuizEngine.Kind.RU_EL -> Text(
            text = q.answer.ru,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            modifier = modifier,
        )
        QuizEngine.Kind.EL_RU -> Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = q.answer.el,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(8.dp))
            FilledTonalIconButton(onClick = onSpeak) {
                Icon(painterResource(R.drawable.ic_volume_up), contentDescription = listenAgain)
            }
        }
        QuizEngine.Kind.LISTEN -> Column(
            modifier = modifier,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FilledTonalIconButton(onClick = onSpeak, modifier = Modifier.size(88.dp)) {
                Icon(
                    painter = painterResource(R.drawable.ic_volume_up),
                    contentDescription = listenAgain,
                    modifier = Modifier.size(40.dp),
                )
            }
            if (checked) {
                Text(
                    text = q.answer.el,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** Russian sentence on top, the Greek one below with a blank per word still missing, four options for the next word. */
@Composable
private fun ColumnScope.SentenceContent(state: SentenceState, vm: QuizViewModel) {
    val steps = state.sentence.steps
    val blank = MaterialTheme.colorScheme.outline
    Text(
        text = state.sentence.word.exRu,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Medium,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 28.dp, bottom = 8.dp),
    )
    Text(
        text = buildAnnotatedString {
            steps.forEachIndexed { i, step ->
                if (i > 0) append(' ')
                if (i < state.step) append(step.shown) else withStyle(SpanStyle(color = blank)) { append("___") }
            }
        },
        style = MaterialTheme.typography.headlineSmall,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp),
    )
    val step = state.current
    if (step != null) {
        step.options.forEachIndexed { i, option ->
            val wrong = i in state.wrong
            OptionCard(
                title = option,
                subtitle = null,
                role = if (wrong) Role.WRONG else Role.NORMAL,
                focused = false,
                enabled = !wrong,
                onClick = { vm.tapPiece(i) },
            )
        }
    } else {
        Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
            SpeakButton(stringResource(R.string.speak_example)) { vm.speakSentence() }
        }
    }
}

private enum class Role { NORMAL, SELECTED, RIGHT, WRONG }

@Composable
private fun OptionCard(
    title: String,
    subtitle: String?,
    role: Role,
    focused: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    val cs = MaterialTheme.colorScheme
    val ac = LocalAnswerColors.current
    val container by animateColorAsState(
        when (role) {
            Role.NORMAL -> cs.surface
            Role.SELECTED -> cs.primaryContainer
            Role.RIGHT -> ac.rightContainer
            Role.WRONG -> ac.wrongContainer
        },
        label = "container",
    )
    val border = when (role) {
        Role.NORMAL -> BorderStroke(1.dp, cs.outlineVariant)
        Role.SELECTED -> BorderStroke(2.dp, cs.primary)
        Role.RIGHT -> BorderStroke(2.dp, ac.rightBorder)
        Role.WRONG -> BorderStroke(2.dp, ac.wrongBorder)
    }

    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        color = container,
        border = border,
        tonalElevation = if (focused) 3.dp else 0.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Normal,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ExamplePanel(
    word: Word,
    showTranslation: Boolean,
    onSpeakWord: () -> Unit,
    onSpeakExample: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = word.exEl, style = MaterialTheme.typography.titleMedium)
            if (showTranslation) {
                Text(
                    text = word.exRu,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 4.dp),
            ) {
                SpeakButton(stringResource(R.string.speak_word), onSpeakWord)
                SpeakButton(stringResource(R.string.speak_example), onSpeakExample)
            }
        }
    }
}

@Composable
private fun SpeakButton(label: String, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, shape = RoundedCornerShape(12.dp)) {
        Icon(
            painter = painterResource(R.drawable.ic_volume_up),
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(label)
    }
}

@Composable
private fun VoiceBanner(text: String, action: String, onClick: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(onClick = onClick) { Text(action) }
        }
    }
}
