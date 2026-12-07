package com.moonsuivi.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.moonsuivi.app.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Fiche complète d'une tâche :
 * actions (appel, SMS, e-mail, photo, fichier), éléments liés (appels, photos/documents, e-mails/SMS)
 * et historique. Tout ce qui est lié à la tâche est rangé dans le dossier de son sujet.
 */
@Composable
fun TacheDetailScreen(id: Long, ouvrir: (Ecran) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val t = rememberData(id) { Repo.tache(id) }
    val appels = rememberData(id) { Repo.appelsTache(id) }
    val documents = rememberData(id) { Repo.documentsTache(id) }
    val echanges = rememberData(id) { Repo.echangesTache(id) }
    val historique = rememberData(id) { Repo.historiqueTache(id) }
    val contacts = rememberData { Repo.contacts() }
    val sujets = rememberData { Repo.sujets() }
    val nomContact = remember(contacts) { contacts.associate { it.id to it.nom } }
    val nomSujet = remember(sujets) { sujets.associate { it.id to it.titre } }
    val colonnes = LocalColonnes.current

    var edition by remember { mutableStateOf(false) }
    var lierAppels by remember { mutableStateOf(false) }
    var lierDocuments by remember { mutableStateOf(false) }
    var lierMessages by remember { mutableStateOf(false) }
    var editAppel by remember { mutableStateOf<Appel?>(null) }
    var editEchange by remember { mutableStateOf<Echange?>(null) }
    var apercu by remember { mutableStateOf<Document?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    val ajouterFichiers = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val tache = Repo.tache(id) ?: return@rememberLauncherForActivityResult
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val n = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri -> runCatching { Fichiers.importer(ctx, uri, tache.sujetId ?: 0L) }.getOrNull() }
                    .map { d -> d.copy(sujetId = tache.sujetId) }
                    .onEach { d -> Repo.lierTache(id, TypeLien.DOCUMENT, Repo.saveDocument(d, notifier = false), notifier = false) }
                    .size
            }
            Repo.notifyChanged()
            message = "📎 $n fichier(s) ajouté(s) à la tâche"
        }
    }

    if (t == null) {
        Vide("Cette tâche n'existe plus.")
        return
    }

    val col = colonnes.firstOrNull { it.id == t.colonneId } ?: colonnes.firstOrNull()
    val photos = documents.filter { it.estImage }
    val fichiers = documents.filter { !it.estImage }

    LazyColumn(
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // ---------- En-tête ----------
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Point(couleurPriorite(t.priorite), 12)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            t.titre,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        BoutonIcone(Icons.Default.Edit, "Modifier la tâche (titre, priorité, échéance, sujet, contact…)") {
                            edition = true
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (col != null) Pastille(col.nom, Color(col.couleur))
                        Pastille("${iconePriorite(t.priorite)} ${libellePriorite(t.priorite)}", couleurPriorite(t.priorite))
                        t.echeance?.let { Pastille("📅 ${jour(it)}", MaterialTheme.colorScheme.secondary) }
                    }
                    if (t.description.isNotBlank()) Text(t.description)
                    t.sujetId?.let { sid ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "📁 ${nomSujet[sid] ?: "Sujet"}",
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f).clickable { ouvrir(Ecran.SujetDetail(sid)) }
                            )
                            TextButton(onClick = { ouvrir(Ecran.Dossier(sid)) }) { Text("📂 Dossier") }
                        }
                    }
                    t.contactId?.let { cid ->
                        Text(
                            "👤 ${nomContact[cid] ?: "Contact"}",
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { ouvrir(Ecran.ContactDetail(cid)) }
                        )
                    }
                    if (colonnes.size > 1) {
                        ChoiceField(
                            "Déplacer vers la colonne",
                            colonnes.map { it.id to it.nom },
                            col?.id ?: 0L,
                            { Repo.moveTache(id, it) }
                        )
                    }
                    if (t.sujetId == null) {
                        Indication("Rattachez la tâche à un sujet (✏) : ses éléments seront rangés automatiquement dans le dossier du sujet.")
                    }
                }
            }
        }

        item {
            Astuce(
                "tache",
                "Depuis une tâche, appelez, écrivez ou prenez une photo : l'élément est lié à la tâche et rangé tout seul " +
                    "dans le dossier du sujet. « + » dans chaque rubrique lie des appels, images ou messages existants. " +
                    "L'historique, en bas, retrace tout ce qui s'est passé."
            )
        }

        // ---------- Actions ----------
        item { SectionTitre("Actions") }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ActionsContact(t.contactId, t.sujetId, t.titre, tacheId = id)
                Infobulle("Ajouter des fichiers du téléphone à la tâche (et au dossier du sujet)") {
                    OutlinedButton(onClick = { ajouterFichiers.launch(arrayOf("*/*")) }) { Text("📎 Ajouter un fichier") }
                }
                if (t.contactId == null) {
                    Indication("Astuce : choisissez un contact pour la tâche (✏) afin d'appeler ou d'écrire en un geste.")
                }
                message?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
            }
        }

        // ---------- Appels liés ----------
        item {
            SectionTitre("📞 Appels liés (${appels.size})") {
                BoutonIcone(Icons.Default.Add, "Lier un ou plusieurs appels à la tâche") { lierAppels = true }
            }
        }
        if (appels.isEmpty()) item { Indication("Aucun appel lié. Les appels passés depuis la tâche s'ajoutent tout seuls.") }
        items(appels, key = { "a${it.id}" }) { a ->
            LigneLiee(onRetirer = { Repo.delierTache(id, TypeLien.APPEL, a.id) }) {
                AppelLigne(a, a.contactId?.let { nomContact[it] }) { editAppel = a }
            }
        }

        // ---------- Photos et documents ----------
        item {
            SectionTitre("🖼 Photos et documents (${documents.size})") {
                BoutonIcone(Icons.Default.Add, "Lier des images ou documents du dossier") { lierDocuments = true }
            }
        }
        if (documents.isEmpty()) item { Indication("Aucune pièce liée. Prenez une photo ou liez des images du dossier.") }
        if (photos.isNotEmpty()) {
            items(photos.chunked(3), key = { l -> "p" + l.joinToString("-") { it.id.toString() } }) { ligne ->
                Row(Modifier.fillMaxWidth()) {
                    ligne.forEach { d -> Miniature(d, Modifier.weight(1f).aspectRatio(1f)) { apercu = d } }
                    repeat(3 - ligne.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        items(fichiers, key = { "d${it.id}" }) { d ->
            LigneLiee(onRetirer = { Repo.delierTache(id, TypeLien.DOCUMENT, d.id) }) {
                Card(onClick = { Fichiers.ouvrir(ctx, d) }, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(iconeFichier(d), modifier = Modifier.width(32.dp))
                        Column(Modifier.weight(1f)) {
                            Text(d.nom, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                            Text("${Fichiers.tailleLisible(d.taille)} · ${jourHeure(d.date)}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        // ---------- E-mails et SMS ----------
        item {
            SectionTitre("✉ E-mails et SMS liés (${echanges.size})") {
                BoutonIcone(Icons.Default.Add, "Lier des e-mails ou SMS existants") { lierMessages = true }
            }
        }
        if (echanges.isEmpty()) item { Indication("Aucun message lié. Les SMS et e-mails envoyés depuis la tâche s'ajoutent tout seuls.") }
        items(echanges, key = { "e${it.id}" }) { e ->
            LigneLiee(onRetirer = { Repo.delierTache(id, TypeLien.ECHANGE, e.id) }) {
                EchangeLigne(e, e.contactId?.let { nomContact[it] }) { editEchange = e }
            }
        }

        // ---------- Historique ----------
        item { SectionTitre("🕘 Historique") }
        items(historique, key = { "h${it.id}" }) { h -> LigneHistoriqueTache(h.date, h.type.icone, h.texte) }
        if (historique.none { it.texte.startsWith("Nouvelle tâche") }) {
            item { LigneHistoriqueTache(t.createdAt, "☑️", "Tâche créée : ${t.titre}") }
        }
    }

    if (edition) TacheDialog(t) { edition = false }
    editAppel?.let { AppelDialog(it) { editAppel = null } }
    editEchange?.let { EchangeDialog(it) { editEchange = null } }
    apercu?.let { d ->
        ApercuPhoto(d = d, onDismiss = { apercu = null }, onActions = {
            apercu = null
            Repo.delierTache(id, TypeLien.DOCUMENT, d.id)
        }, libelleAction = "Retirer de la tâche")
    }
    if (lierAppels) LierAppelsDialog(t, appels.map { it.id }.toSet(), nomContact) { lierAppels = false }
    if (lierDocuments) LierDocumentsDialog(t, documents.map { it.id }.toSet()) { lierDocuments = false }
    if (lierMessages) LierMessagesDialog(t, echanges.map { it.id }.toSet(), nomContact) { lierMessages = false }
}

/** Élément lié + bouton pour le retirer de la tâche. */
@Composable
private fun LigneLiee(onRetirer: () -> Unit, contenu: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { contenu() }
        BoutonIcone(Icons.Default.Close, "Retirer de la tâche (l'élément reste dans le dossier)", onClick = onRetirer)
    }
}

@Composable
private fun LigneHistoriqueTache(date: Long, icone: String, texte: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
        Text(
            SimpleDateFormat("dd/MM HH:mm", Locale.FRANCE).format(Date(date)),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(76.dp)
        )
        Text(icone, modifier = Modifier.width(28.dp))
        Text(texte, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
    }
    HorizontalDivider()
}

// ---------- Choix des éléments à lier ----------

@Composable
private fun <T> ChoixElementsDialog(
    titre: String,
    elements: List<T>,
    dejaLies: Set<Long>,
    idDe: (T) -> Long,
    vide: String,
    entete: (@Composable () -> Unit)? = null,
    ligne: @Composable (T) -> Unit,
    onValider: (Set<Long>) -> Unit,
    onDismiss: () -> Unit
) {
    var choix by remember { mutableStateOf(emptySet<Long>()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(titre) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                entete?.invoke()
                if (elements.isEmpty()) Indication(vide)
                elements.forEach { el ->
                    val eid = idDe(el)
                    val lie = eid in dejaLies
                    val coche = lie || eid in choix
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !lie) { choix = if (eid in choix) choix - eid else choix + eid },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = coche,
                            enabled = !lie,
                            onCheckedChange = { choix = if (it) choix + eid else choix - eid }
                        )
                        Box(Modifier.weight(1f)) { ligne(el) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onValider(choix); onDismiss() }, enabled = choix.isNotEmpty()) {
                Text(if (choix.isEmpty()) "Lier" else "Lier (${choix.size})")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } }
    )
}

@Composable
private fun LierAppelsDialog(t: Tache, dejaLies: Set<Long>, nomContact: Map<Long, String>, onDismiss: () -> Unit) {
    val tous = rememberData { Repo.appelsRecents(300) }
    var seulementContact by remember { mutableStateOf(t.contactId != null) }
    // Appels du contact de la tâche, puis ceux du sujet, puis les autres
    val appels = remember(tous, seulementContact) {
        tous.filter { !seulementContact || it.contactId == t.contactId }
            .sortedWith(
                compareByDescending<Appel> { it.contactId != null && it.contactId == t.contactId }
                    .thenByDescending { it.sujetId != null && it.sujetId == t.sujetId }
                    .thenByDescending { it.date }
            )
    }
    ChoixElementsDialog(
        titre = "Lier des appels",
        elements = appels,
        dejaLies = dejaLies,
        idDe = { it.id },
        vide = "Aucun appel à afficher.",
        entete = if (t.contactId != null) ({
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Seulement avec ${t.contactId?.let { nomContact[it] } ?: "le contact"}",
                    modifier = Modifier.weight(1f)
                )
                Switch(checked = seulementContact, onCheckedChange = { seulementContact = it })
            }
        }) else null,
        ligne = { a ->
            Column(Modifier.padding(vertical = 6.dp)) {
                Text(
                    (a.contactId?.let { nomContact[it] } ?: a.numero.ifBlank { "Numéro masqué" }) +
                        if (a.fichier != null) "  🎙" else "",
                    fontWeight = FontWeight.SemiBold
                )
                Text("${a.type.label} · ${jourHeure(a.date)} · ${duree(a.dureeSec)}", style = MaterialTheme.typography.bodySmall)
            }
        },
        onValider = { ids ->
            ids.forEach { Repo.lierTache(t.id, TypeLien.APPEL, it, notifier = false) }
            Repo.notifyChanged()
        },
        onDismiss = onDismiss
    )
}

@Composable
private fun LierDocumentsDialog(t: Tache, dejaLies: Set<Long>, onDismiss: () -> Unit) {
    val sujetId = t.sujetId
    val docs = rememberData(sujetId) { sujetId?.let { Repo.documentsSujet(it) } ?: emptyList() }
    var imagesSeulement by remember { mutableStateOf(true) }
    val liste = docs.filter { !imagesSeulement || it.estImage }
    ChoixElementsDialog(
        titre = "Lier des images du dossier",
        elements = liste,
        dejaLies = dejaLies,
        idDe = { it.id },
        vide = if (sujetId == null) "Rattachez d'abord la tâche à un sujet (✏) pour choisir des images de son dossier."
        else "Le dossier du sujet ne contient pas encore d'image.",
        entete = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Images seulement", modifier = Modifier.weight(1f))
                Switch(checked = imagesSeulement, onCheckedChange = { imagesSeulement = it })
            }
        },
        ligne = { d ->
            Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (d.estImage) {
                    Miniature(d, Modifier.size(56.dp)) {}
                } else {
                    Text(iconeFichier(d), modifier = Modifier.width(56.dp))
                }
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(d.nom, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(jourHeure(d.date), style = MaterialTheme.typography.labelSmall)
                }
            }
        },
        onValider = { ids ->
            ids.forEach { Repo.lierTache(t.id, TypeLien.DOCUMENT, it, notifier = false) }
            Repo.notifyChanged()
        },
        onDismiss = onDismiss
    )
}

@Composable
private fun LierMessagesDialog(t: Tache, dejaLies: Set<Long>, nomContact: Map<Long, String>, onDismiss: () -> Unit) {
    val messages = rememberData(t.contactId, t.sujetId) {
        ((t.contactId?.let { Repo.echangesContact(it) } ?: emptyList()) +
            (t.sujetId?.let { Repo.echangesSujet(it) } ?: emptyList()))
            .distinctBy { it.id }
            .sortedByDescending { it.date }
    }
    ChoixElementsDialog(
        titre = "Lier des e-mails ou SMS",
        elements = messages,
        dejaLies = dejaLies,
        idDe = { it.id },
        vide = "Aucun message du contact ou du sujet de la tâche.",
        ligne = { e ->
            Column(Modifier.padding(vertical = 6.dp)) {
                Text("${e.canal.icone} " + (e.contactId?.let { nomContact[it] } ?: e.adresse), fontWeight = FontWeight.SemiBold)
                if (e.objet.isNotBlank()) Text(e.objet, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(jourHeure(e.date), style = MaterialTheme.typography.labelSmall)
            }
        },
        onValider = { ids ->
            ids.forEach { Repo.lierTache(t.id, TypeLien.ECHANGE, it, notifier = false) }
            Repo.notifyChanged()
        },
        onDismiss = onDismiss
    )
}
