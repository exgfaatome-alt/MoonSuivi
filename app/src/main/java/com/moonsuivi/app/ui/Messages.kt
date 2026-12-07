package com.moonsuivi.app.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moonsuivi.app.data.*
import com.moonsuivi.app.mail.Courrier
import com.moonsuivi.app.messages.Sms
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class TypeMessage { EMAIL, SMS }

private fun destinationDe(contactId: Long?, type: TypeMessage): String {
    val c = contactId?.let { Repo.contact(it) } ?: return ""
    return if (type == TypeMessage.EMAIL) emailsDe(c).firstOrNull() ?: "" else telephonesDe(c).firstOrNull() ?: ""
}

/**
 * Rédaction d'un e-mail ou d'un SMS.
 * - E-mail : envoi direct si la messagerie est configurée (Réglages), sinon ouverture de l'appli e-mail.
 * - SMS : envoi direct depuis l'appli.
 * Le message est enregistré dans l'historique du contact (et du sujet choisi).
 */
@Composable
fun MessageDialog(
    type: TypeMessage,
    contactId: Long? = null,
    sujetId: Long? = null,
    objet: String = "",
    destination: String? = null,
    compteId: Long? = null,
    tacheId: Long? = null,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val contacts = rememberData { Repo.contacts() }
    val sujets = rememberData { Repo.sujets() }
    val comptes = rememberData { Repo.comptesMail().filter { it.configure } }
    var compteChoisi by remember { mutableStateOf(compteId) }
    val compte = comptes.firstOrNull { it.id == compteChoisi } ?: comptes.firstOrNull()
    var mode by remember { mutableStateOf(type) }
    var cid by remember { mutableStateOf(contactId) }
    var sid by remember { mutableStateOf(sujetId) }
    var dest by remember { mutableStateOf(destination ?: destinationDe(contactId, type)) }
    var obj by remember { mutableStateOf(objet) }
    var texte by remember { mutableStateOf("") }
    var envoi by remember { mutableStateOf(false) }
    var erreur by remember { mutableStateOf<String?>(null) }
    var pieces by remember { mutableStateOf(emptySet<Long>()) }
    var choixPieces by remember { mutableStateOf(false) }
    val docsDossier = rememberData(sid, tacheId) {
        ((tacheId?.let { Repo.documentsTache(it) } ?: emptyList()) +
            (sid?.let { Repo.documentsSujet(it) } ?: emptyList())).distinctBy { it.id }
    }
    val fichiersJoints = docsDossier.filter { it.id in pieces }

    fun journaliser(canal: Canal, messageId: String?) {
        val adresse = dest.trim()
        val contact = cid
            ?: (if (mode == TypeMessage.EMAIL) Repo.findContactByEmail(adresse) else Repo.findContactByPhone(adresse))?.id
        val idEchange = Repo.saveEchange(
            Echange(
                canal = canal,
                compteId = if (canal.estEmail) compte?.id else null,
                contactId = contact,
                sujetId = sid,
                adresse = adresse,
                objet = if (mode == TypeMessage.EMAIL) obj else "",
                contenu = if (canal.estEmail && fichiersJoints.isNotEmpty())
                    texte + "\n\n📎 " + fichiersJoints.joinToString(", ") { it.nom } else texte,
                messageId = messageId
            )
        )
        // Envoyé depuis une tâche : le message est lié à la tâche (et rangé dans le dossier de son sujet)
        if (tacheId != null) Repo.lierTache(tacheId, TypeLien.ECHANGE, idEchange)
    }

    fun envoyerSms() {
        try {
            Sms.envoyer(ctx, dest.trim(), texte)
            journaliser(Canal.SMS_ENVOYE, null)
            onDismiss()
        } catch (e: Exception) {
            erreur = "Échec de l'envoi : ${e.message}"
        }
    }

    val permissionSms = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) {
            envoyerSms()
        } else {
            Sms.ouvrirAppli(ctx, dest.trim(), texte)
            journaliser(Canal.SMS_ENVOYE, null)
            onDismiss()
        }
    }

    fun envoyer() {
        erreur = null
        when {
            mode == TypeMessage.SMS -> {
                if (Sms.peutEnvoyer(ctx)) envoyerSms() else permissionSms.launch(Manifest.permission.SEND_SMS)
            }
            compte != null -> {
                envoi = true
                scope.launch {
                    try {
                        val mid = withContext(Dispatchers.IO) {
                            Courrier.envoyer(compte.config(), dest.trim(), obj, texte, fichiersJoints.map { java.io.File(it.chemin) })
                        }
                        journaliser(Canal.EMAIL_ENVOYE, mid)
                        onDismiss()
                    } catch (e: Exception) {
                        erreur = "Échec de l'envoi : ${e.message}"
                        envoi = false
                    }
                }
            }
            else -> {
                if (fichiersJoints.isEmpty()) ecrireEmail(ctx, dest, obj, texte)
                else Fichiers.emailAvecPieces(ctx, dest, obj, texte, fichiersJoints.map { java.io.File(it.chemin) })
                journaliser(Canal.EMAIL_ENVOYE, null)
                onDismiss()
            }
        }
    }

    FormDialog(
        titre = if (mode == TypeMessage.EMAIL) "Nouvel e-mail" else "Nouveau SMS",
        onDismiss = { if (!envoi) onDismiss() },
        onSave = { envoyer() },
        saveEnabled = !envoi && dest.isNotBlank() && texte.isNotBlank(),
        libelleOk = if (envoi) "Envoi…" else "Envoyer"
    ) {
        Row {
            FilterChip(
                selected = mode == TypeMessage.EMAIL,
                onClick = { mode = TypeMessage.EMAIL; dest = destinationDe(cid, TypeMessage.EMAIL) },
                label = { Text("E-mail") },
                leadingIcon = { Icon(Icons.Default.Email, null) }
            )
            Spacer(Modifier.width(8.dp))
            FilterChip(
                selected = mode == TypeMessage.SMS,
                onClick = { mode = TypeMessage.SMS; dest = destinationDe(cid, TypeMessage.SMS) },
                label = { Text("SMS") },
                leadingIcon = { Icon(Icons.Default.Send, null) }
            )
        }
        ChoiceField("Contact", optionsContacts(contacts), cid, { cid = it; dest = destinationDe(it, mode) })
        OutlinedTextField(
            value = dest,
            onValueChange = { dest = it },
            label = { Text(if (mode == TypeMessage.EMAIL) "À (adresse e-mail)" else "À (numéro)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (mode == TypeMessage.EMAIL) KeyboardType.Email else KeyboardType.Phone
            ),
            modifier = Modifier.fillMaxWidth()
        )
        if (mode == TypeMessage.EMAIL) {
            OutlinedTextField(
                value = obj, onValueChange = { obj = it },
                label = { Text("Objet") }, singleLine = true, modifier = Modifier.fillMaxWidth()
            )
        }
        OutlinedTextField(
            value = texte, onValueChange = { texte = it },
            label = { Text("Message") }, minLines = 5, modifier = Modifier.fillMaxWidth()
        )
        ChoiceField("Rattacher au sujet", optionsSujets(sujets), sid, { sid = it; pieces = emptySet() })
        if (mode == TypeMessage.EMAIL && docsDossier.isNotEmpty()) {
            Infobulle("Joindre des photos ou documents du dossier de ce sujet") {
                OutlinedButton(onClick = { choixPieces = true }) {
                    Text(if (pieces.isEmpty()) "📎 Joindre des pièces du dossier" else "📎 ${pieces.size} pièce(s) jointe(s)")
                }
            }
        }
        if (mode == TypeMessage.EMAIL && comptes.size > 1) {
            ChoiceField(
                "Envoyer depuis",
                comptes.map<CompteMail, Pair<Long?, String>> { it.id to "${it.libelle} (${it.utilisateur})" },
                compte?.id,
                { compteChoisi = it }
            )
        }
        Text(
            when {
                mode == TypeMessage.SMS -> "Le SMS est envoyé directement depuis votre forfait."
                compte != null -> "Envoyé depuis ${compte.utilisateur}."
                else -> "Aucune boîte mail configurée : l'e-mail s'ouvrira dans votre appli de messagerie. " +
                    "Ajoutez une boîte dans Réglages ⚙ pour envoyer directement."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (envoi) LinearProgressIndicator(Modifier.fillMaxWidth())
        erreur?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }

    if (choixPieces) {
        ChoixPiecesDialog(docsDossier, pieces, { pieces = it }) { choixPieces = false }
    }
}

@Composable
fun EchangeLigne(e: Echange, contact: String?, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            Text(e.canal.icone, fontSize = 20.sp, modifier = Modifier.width(30.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    contact ?: e.adresse.ifBlank { "Inconnu" },
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text("${e.canal.label} · ${jourHeure(e.date)}", style = MaterialTheme.typography.bodySmall)
                if (e.objet.isNotBlank()) {
                    Text(e.objet, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (e.contenu.isNotBlank()) {
                    Text(
                        e.contenu,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/** Détail d'un e-mail / SMS (ou saisie d'un échange partagé depuis une autre appli). */
@Composable
fun EchangeDialog(initial: Echange, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val comptesBoites = rememberData { Repo.comptesMail() }
    val contacts = rememberData { Repo.contacts() }
    val sujets = rememberData { Repo.sujets() }
    var e by remember(initial) { mutableStateOf(initial) }
    var repondre by remember { mutableStateOf<TypeMessage?>(null) }
    val nouveau = initial.id == 0L

    FormDialog(
        titre = if (nouveau) "Enregistrer un échange" else "${e.canal.icone} ${e.canal.label}",
        onDismiss = onDismiss,
        onSave = {
            val adresse = e.adresse.ifBlank {
                val c = e.contactId?.let { Repo.contact(it) }
                if (c == null) "" else if (e.canal.estEmail) emailsDe(c).firstOrNull() ?: "" else telephonesDe(c).firstOrNull() ?: ""
            }
            Repo.saveEchange(e.copy(adresse = adresse))
            onDismiss()
        },
        saveEnabled = e.contenu.isNotBlank() || e.objet.isNotBlank(),
        onDelete = if (!nouveau) ({ Repo.deleteEchange(initial.id); onDismiss() }) else null
    ) {
        if (nouveau) {
            ChoiceField("Type", Canal.values().map { it to "${it.icone} ${it.label}" }, e.canal, { e = e.copy(canal = it) })
            OutlinedTextField(
                value = e.objet, onValueChange = { e = e.copy(objet = it) },
                label = { Text("Objet") }, singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = e.contenu, onValueChange = { e = e.copy(contenu = it) },
                label = { Text("Contenu") }, minLines = 4, maxLines = 12, modifier = Modifier.fillMaxWidth()
            )
        } else {
            Text("${jourHeure(e.date)} · ${e.adresse}", style = MaterialTheme.typography.bodySmall)
            e.compteId?.let { cid -> comptesBoites.firstOrNull { it.id == cid } }?.let { b ->
                Text("📮 Boîte : ${b.libelle}", style = MaterialTheme.typography.labelSmall)
            }
            if (e.objet.isNotBlank()) Text(e.objet, fontWeight = FontWeight.Bold)
            SelectionContainer {
                Text(e.contenu.ifBlank { "(message vide)" }, style = MaterialTheme.typography.bodyMedium)
            }
        }
        ChoiceField("Contact", optionsContacts(contacts), e.contactId, { e = e.copy(contactId = it) })
        ChoiceField("Sujet", optionsSujets(sujets), e.sujetId, { e = e.copy(sujetId = it) })
        if (!nouveau) TachesLiees(TypeLien.ECHANGE, initial.id)
        if (!nouveau && e.contactId != null) {
            Row {
                TextButton(onClick = {
                    repondre = if (e.canal.estEmail) TypeMessage.EMAIL else TypeMessage.SMS
                }) { Text("Répondre") }
                TextButton(onClick = {
                    e.contactId?.let { Repo.contact(it) }?.let { appeler(ctx, it.telephone) }
                }) { Text("Appeler") }
            }
        }
    }

    repondre?.let { t ->
        val objetReponse = when {
            t != TypeMessage.EMAIL || e.objet.isBlank() -> ""
            normaliserObjet(e.objet) != e.objet.trim().lowercase() -> e.objet
            else -> "RE: " + e.objet
        }
        MessageDialog(
            type = t,
            contactId = e.contactId,
            sujetId = e.sujetId,
            objet = objetReponse,
            destination = e.adresse.ifBlank { null },
            compteId = e.compteId,
            onDismiss = { repondre = null; onDismiss() }
        )
    }
}

/** Choisir qui appeler (depuis un sujet). */
@Composable
fun ChoixAppelDialog(contactIds: List<Long>, sujetId: Long? = null, tacheId: Long? = null, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val tous = rememberData { Repo.contacts() }
    val liste = remember(tous, contactIds) {
        val lies = tous.filter { it.id in contactIds && telephonesDe(it).isNotEmpty() }
        lies.ifEmpty { tous.filter { telephonesDe(it).isNotEmpty() } }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Appeler") },
        text = {
            if (liste.isEmpty()) {
                Text("Aucun contact avec un numéro de téléphone.")
            } else {
                LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    items(liste, key = { it.id }) { c ->
                        telephonesDe(c).forEach { num ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { appeler(ctx, num, sujetId, tacheId); onDismiss() }
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Phone, null)
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(c.nom, fontWeight = FontWeight.SemiBold)
                                    Text(num, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fermer") } }
    )
}

/**
 * Boutons Appeler / SMS / E-mail pour un contact (depuis une tâche, un sujet…).
 * L'appel, le SMS ou l'e-mail est automatiquement rattaché au sujet [sujetId].
 * [compact] = petites icônes (cartes du kanban), sinon boutons avec libellé.
 */
@Composable
fun ActionsContact(
    contactId: Long?,
    sujetId: Long?,
    objet: String,
    compact: Boolean = false,
    tacheId: Long? = null
) {
    val ctx = LocalContext.current
    val contact = rememberData(contactId) { contactId?.let { Repo.contact(it) } }
    var redaction by remember { mutableStateOf<TypeMessage?>(null) }
    var choixAppel by remember { mutableStateOf(false) }
    val tel = contact?.let { telephonesDe(it) }.orEmpty()
    val mails = contact?.let { emailsDe(it) }.orEmpty()
    var photoEnCours by rememberSaveable { mutableStateOf<String?>(null) }

    // Photo prise depuis une tâche : rangée dans le dossier du sujet et liée à la tâche
    val prendrePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val chemin = photoEnCours
        photoEnCours = null
        if (chemin != null) {
            val f = java.io.File(chemin)
            if (ok && f.exists() && f.length() > 0) {
                val idDoc = Repo.saveDocument(
                    Document(
                        sujetId = sujetId, type = TypeDocument.PHOTO, nom = f.name,
                        chemin = chemin, mime = "image/jpeg", taille = f.length()
                    )
                )
                if (tacheId != null) Repo.lierTache(tacheId, TypeLien.DOCUMENT, idDoc)
            } else {
                f.delete()
            }
        }
    }
    val surPhoto: () -> Unit = {
        val f = Fichiers.nouvellePhoto(ctx, sujetId ?: 0L)
        photoEnCours = f.absolutePath
        runCatching { prendrePhoto.launch(Fichiers.uriPour(ctx, f)) }.onFailure { photoEnCours = null }
    }

    val surAppel: () -> Unit = {
        if (tel.size == 1) {
            appeler(ctx, tel[0], sujetId, tacheId)
        } else {
            choixAppel = true
        }
    }

    if (compact) {
        if (contact == null && tacheId == null) return
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (contact != null) {
                IconButton(onClick = surAppel, enabled = tel.isNotEmpty(), modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Phone, "Appeler ${contact.nom}", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { redaction = TypeMessage.SMS }, enabled = tel.isNotEmpty(), modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Send, "SMS à ${contact.nom}", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { redaction = TypeMessage.EMAIL }, enabled = mails.isNotEmpty(), modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Email, "E-mail à ${contact.nom}", modifier = Modifier.size(18.dp))
                }
            }
            if (tacheId != null) {
                IconButton(onClick = surPhoto, modifier = Modifier.size(32.dp)) {
                    Text("📷", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    } else {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Infobulle(if (contact != null) "Appeler ${contact.nom}" else "Choisir un contact à appeler") {
                FilledTonalButton(onClick = surAppel, enabled = contact == null || tel.isNotEmpty()) {
                    Icon(Icons.Default.Phone, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Appeler")
                }
            }
            Infobulle("Envoyer un SMS (rangé avec la tâche et le sujet)") {
                FilledTonalButton(onClick = { redaction = TypeMessage.SMS }, enabled = contact == null || tel.isNotEmpty()) {
                    Text("SMS")
                }
            }
            Infobulle("Envoyer un e-mail (rangé avec la tâche et le sujet)") {
                FilledTonalButton(onClick = { redaction = TypeMessage.EMAIL }, enabled = contact == null || mails.isNotEmpty()) {
                    Text("E-mail")
                }
            }
            if (tacheId != null) {
                Infobulle("Prendre une photo : elle est liée à la tâche et rangée dans le dossier du sujet") {
                    FilledTonalButton(onClick = surPhoto) { Text("📷 Photo") }
                }
            }
        }
    }

    if (choixAppel) ChoixAppelDialog(listOfNotNull(contactId), sujetId, tacheId) { choixAppel = false }
    redaction?.let { t ->
        MessageDialog(
            type = t,
            contactId = contactId,
            sujetId = sujetId,
            objet = if (t == TypeMessage.EMAIL) objet else "",
            tacheId = tacheId,
            onDismiss = { redaction = null }
        )
    }
}
