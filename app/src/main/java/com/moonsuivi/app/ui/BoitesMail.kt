package com.moonsuivi.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.moonsuivi.app.data.CompteMail
import com.moonsuivi.app.data.Repo
import com.moonsuivi.app.mail.Courrier
import com.moonsuivi.app.mail.MailWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Liste des boîtes mail suivies (Réglages). */
@Composable
fun ListeBoitesMail() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { Courrier.migrerAncienneBoite(ctx) } }
    val comptes = rememberData { Repo.comptesMail() }
    var edition by remember { mutableStateOf<CompteMail?>(null) }
    var enCours by remember { mutableStateOf<Long?>(null) }
    var resultat by remember { mutableStateOf<String?>(null) }

    fun tester(id: Long) {
        val compte = Repo.compteMail(id) ?: return
        enCours = id
        resultat = "Connexion à ${compte.libelle}…"
        scope.launch {
            resultat = withContext(Dispatchers.IO) {
                try {
                    Courrier.tester(compte.config())
                    val n = Courrier.synchroniserCompte(ctx, compte)
                    "✅ ${compte.libelle} : connexion réussie — $n e-mail(s) importé(s)"
                } catch (e: Exception) {
                    "❌ ${compte.libelle} : ${e.message ?: e.javaClass.simpleName}"
                }
            }
            enCours = null
        }
    }

    if (comptes.isEmpty()) {
        Indication("Aucune boîte mail. Ajoutez-en une pour suivre et envoyer les e-mails de vos contacts.")
    }
    comptes.forEach { c ->
        Card(
            onClick = { edition = c },
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("📮", modifier = Modifier.width(30.dp))
                Column(Modifier.weight(1f)) {
                    Text(c.libelle, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (c.nom.isNotBlank() && c.nom != c.utilisateur) {
                        Text(c.utilisateur, style = MaterialTheme.typography.bodySmall)
                    }
                    Text(
                        when {
                            c.erreur != null -> "⚠ ${c.erreur}"
                            c.dernierSync > 0 -> "Relevée le ${jourHeure(c.dernierSync)}" + if (c.auto) " · auto" else " · manuelle"
                            else -> "Jamais relevée"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (c.erreur != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2
                    )
                }
                if (enCours == c.id) {
                    CircularProgressIndicator(Modifier.size(24.dp).padding(end = 4.dp))
                } else {
                    BoutonIcone(Icons.Default.Refresh, "Relever ${c.libelle} maintenant", enabled = enCours == null) {
                        tester(c.id)
                    }
                }
            }
        }
    }
    OutlinedButton(onClick = { edition = CompteMail() }, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Default.Add, null)
        Spacer(Modifier.width(8.dp))
        Text("Ajouter une boîte mail")
    }
    resultat?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    Indication(
        "Toutes les boîtes sont relevées toutes les 30 min (si « relève automatique »). Seuls les e-mails échangés " +
            "avec vos contacts sont importés. À l'envoi d'un e-mail, vous choisissez la boîte d'expédition."
    )

    edition?.let { c ->
        CompteMailDialog(
            initial = c,
            onDismiss = { edition = null },
            onEnregistre = { id -> tester(id) }
        )
    }
}

@Composable
private fun CompteMailDialog(initial: CompteMail, onDismiss: () -> Unit, onEnregistre: (Long) -> Unit) {
    val ctx = LocalContext.current
    var c by remember(initial) { mutableStateOf(initial) }
    var fournisseur by remember { mutableStateOf("") }
    var imapPort by remember(initial) { mutableStateOf(initial.imapPort.toString()) }
    var smtpPort by remember(initial) { mutableStateOf(initial.smtpPort.toString()) }
    val complet = c.utilisateur.isNotBlank() && c.motDePasse.isNotBlank() && c.imapHote.isNotBlank() && c.smtpHote.isNotBlank()

    FormDialog(
        titre = if (initial.id == 0L) "Nouvelle boîte mail" else "Boîte mail",
        onDismiss = onDismiss,
        onSave = {
            val id = Repo.saveCompteMail(
                c.copy(imapPort = imapPort.toIntOrNull() ?: 993, smtpPort = smtpPort.toIntOrNull() ?: 465)
            )
            MailWorker.planifier(ctx)
            onDismiss()
            onEnregistre(id)
        },
        saveEnabled = complet,
        libelleOk = "Enregistrer et tester",
        onDelete = if (initial.id != 0L) ({ Repo.deleteCompteMail(initial.id); MailWorker.planifier(ctx); onDismiss() }) else null
    ) {
        ChoiceField(
            "Fournisseur",
            listOf("" to "Choisir pour préremplir…") + Courrier.FOURNISSEURS.map { it.first to it.first },
            fournisseur,
            { nom ->
                fournisseur = nom
                Courrier.FOURNISSEURS.firstOrNull { it.first == nom }?.second?.let { p ->
                    c = c.copy(imapHote = p.imapHote, smtpHote = p.smtpHote)
                    imapPort = p.imapPort.toString()
                    smtpPort = p.smtpPort.toString()
                    if (c.nom.isBlank()) c = c.copy(nom = nom)
                }
            }
        )
        OutlinedTextField(
            value = c.nom, onValueChange = { c = c.copy(nom = it) },
            label = { Text("Nom de la boîte (ex. Pro, Perso)") }, singleLine = true, modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = c.utilisateur, onValueChange = { c = c.copy(utilisateur = it) },
            label = { Text("Adresse e-mail") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = c.motDePasse, onValueChange = { c = c.copy(motDePasse = it) },
            label = { Text("Mot de passe (d'application)") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = c.imapHote, onValueChange = { c = c.copy(imapHote = it) },
                label = { Text("Serveur IMAP") }, singleLine = true, modifier = Modifier.weight(2f)
            )
            OutlinedTextField(
                value = imapPort, onValueChange = { imapPort = it.filter { ch -> ch.isDigit() } },
                label = { Text("Port") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = c.smtpHote, onValueChange = { c = c.copy(smtpHote = it) },
                label = { Text("Serveur SMTP") }, singleLine = true, modifier = Modifier.weight(2f)
            )
            OutlinedTextField(
                value = smtpPort, onValueChange = { smtpPort = it.filter { ch -> ch.isDigit() } },
                label = { Text("Port") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f)
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Relève automatique (toutes les 30 min)", modifier = Modifier.weight(1f))
            Switch(checked = c.auto, onCheckedChange = { c = c.copy(auto = it) })
        }
        Indication(
            "Gmail : activez la validation en 2 étapes puis créez un « mot de passe d'application » " +
                "sur myaccount.google.com/apppasswords et saisissez-le ici (pas votre mot de passe habituel)."
        )
    }
}
