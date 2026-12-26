package it.imbusta.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import it.imbusta.app.AppModel
import it.imbusta.app.data.*
import it.imbusta.app.platform.*

// L'avviso di esportare i dati e, su Android, le copie automatiche.

private const val WARNING = "M12 4L2.5 20h19zM12 10v5M12 17.5v.1"
private val pale = Color(0xFFFDF6E3)

/** In dashboard: la copia automatica che non riesce o, se è ora, l'invito a esportare. false = niente da dire. */
@Composable
internal fun CopyNotice(m: AppModel, export: () -> Unit, chooseFolder: () -> Unit): Boolean {
    val data = m.data
    // L'ora si guarda quando la dashboard si apre o cambia qualcosa.
    val asks = remember(data) { data.asksCopy(now()) }
    val last = data.lastExport
    when {
        data.copyFolder != null && data.copyFailed -> Notice(
            WARNING, "La copia automatica non funziona",
            "Non riesco a scrivere in ${data.copyPlace}." + (data.lastCopy?.let { " L'ultima copia è del ${shortDate(it)}." } ?: ""),
            "Spegnila", m::stopCopies, "Scegli la cartella", chooseFolder, warning = true,
        )
        asks -> Notice(
            Icons.EXPORT, "Salva una copia dei tuoi dati",
            if (last == null) "Non l'hai ancora mai fatto. Se perdi o cambi il telefono, con la copia ritrovi tutto."
            else "L'ultima è del ${longDate(last)}. Da allora hai cambiato qualcosa.",
            "Più tardi", m::exportLater, "Esporta i dati", export,
        )
        else -> return false
    }
    return true
}

@Composable
private fun Notice(icon: String, title: String, text: String, no: String, onNo: () -> Unit, yes: String, onYes: () -> Unit, warning: Boolean = false) {
    val shape = RoundedCornerShape(12.dp)
    Column(Modifier.fillMaxWidth().background(if (warning) pale else Color.White, shape).then(if (warning) Modifier.border(1.5.dp, C.yellow, shape) else Modifier).padding(16.dp)) {
        Row(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp)) {
            Icon(icon, C.felt)
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                T(title, weight = 700)
                T(text, size = 15, color = if (warning) C.ink else C.muted)
            }
        }
        Row(Modifier.padding(top = 14.dp).height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
            Btn(no, onNo, Modifier.weight(1f).fillMaxHeight(), 48.dp, Color.White, C.felt, FAINT)
            Btn(yes, onYes, Modifier.weight(1.5f).fillMaxHeight(), 48.dp)
        }
    }
}

@Composable
internal fun CopyOption(m: AppModel, chooseFolder: () -> Unit) {
    val on = m.data.copyFolder != null
    Option(
        "Copia automatica", "Quando esci da Imbusta, se hai cambiato qualcosa salva una copia nella cartella che scegli.",
        on, { if (it) chooseFolder() else m.stopCopies() },
        if (!on) null else ({
            Column(Modifier.fillMaxWidth().background(C.ground, RoundedCornerShape(10.dp)).padding(12.dp), Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        T(m.data.copyPlace, size = 16, weight = 700)
                        val last = m.data.lastCopy
                        when {
                            m.data.copyFailed -> T("Non riesco a scriverci: scegli un'altra cartella", size = 15, weight = 600, color = C.missing)
                            last != null -> T("Ultima copia: ${dayAndTime(last)}", size = 15, color = C.muted)
                        }
                    }
                    Btn("Cambia", chooseFolder, height = 48.dp, background = Color.White, color = C.felt, outline = C.felt)
                }
                T("Una copia al giorno, restano le ultime $COPIES_KEPT. Per riaverne una: Importa magazzino e giochi.", size = 15, color = C.muted)
            }
        }),
    )
}

@Composable
internal fun RemindCard(m: AppModel) = Card(padding = PaddingValues(16.dp, 14.dp)) {
    var open by rememberSaveable { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    T("Ricordami di esportare", weight = 700)
    T("Un avviso in dashboard, solo se i dati sono cambiati.", Modifier.padding(bottom = 10.dp), size = 15, color = C.muted)
    Box {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape).border(1.5.dp, C.border, shape)
                .clickable(onClickLabel = "Scegli ogni quanto", role = Role.DropdownList) { open = true }.padding(horizontal = 14.dp),
            Arrangement.SpaceBetween, Alignment.CenterVertically,
        ) {
            T(m.data.remind.label, weight = 600)
            Icon(if (open) Icons.UP else Icons.DOWN, C.felt, size = 20.dp)
        }
        DropdownMenu(open, { open = false }, shape = RoundedCornerShape(10.dp), containerColor = Color.White) {
            Reminder.entries.forEach { choice ->
                val on = choice == m.data.remind
                Row(
                    Modifier.width(300.dp).padding(horizontal = 6.dp).clip(RoundedCornerShape(7.dp)).background(if (on) C.ground else Color.White)
                        .selectable(on, role = Role.RadioButton) { m.setRemind(choice); open = false }.heightIn(min = 48.dp).padding(12.dp, 10.dp),
                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                ) {
                    T(choice.label, Modifier.weight(1f), weight = 700)
                    Icon(Icons.CHECK, if (on) C.felt else Color.Transparent, size = 22.dp)
                }
            }
        }
    }
}
