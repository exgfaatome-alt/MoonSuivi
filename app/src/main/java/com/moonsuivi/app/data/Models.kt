package com.moonsuivi.app.data

/** Colonne du kanban (configurable). « terminee » = les tâches de cette colonne sont considérées comme faites. */
data class Colonne(
    val id: Long = 0,
    val nom: String = "",
    val ordre: Int = 0,
    val couleur: Long = 0xFF1976D2,
    val terminee: Boolean = false,
    val limite: Int = 0
)

data class Categorie(
    val id: Long = 0,
    val nom: String = "",
    val couleur: Long = 0xFF1976D2
)

enum class TypeJournal(val label: String, val icone: String) {
    NOTE("Note", "✏️"),
    TACHE("Tâche", "☑️"),
    SUJET("Sujet", "📁")
}

data class EntreeJournal(
    val id: Long = 0,
    val date: Long = System.currentTimeMillis(),
    val type: TypeJournal = TypeJournal.NOTE,
    val texte: String = "",
    val sujetId: Long? = null,
    val contactId: Long? = null,
    val tacheId: Long? = null
)

/** Couleurs proposées pour les colonnes et les catégories. */
val PALETTE: List<Long> = listOf(
    0xFF1976D2, 0xFF00897B, 0xFF2E7D32, 0xFFF57C00,
    0xFFD32F2F, 0xFF8E24AA, 0xFF5D4037, 0xFF546E7A
)

enum class StatutSujet(val label: String) {
    OUVERT("Ouvert"),
    EN_COURS("En cours"),
    EN_ATTENTE("En attente"),
    CLOS("Clos")
}

enum class TypeAppel(val label: String) {
    ENTRANT("Entrant"),
    SORTANT("Sortant"),
    MANQUE("Manqué"),
    AUTRE("Autre")
}

const val PRIORITE_BASSE = 0
const val PRIORITE_NORMALE = 1
const val PRIORITE_HAUTE = 2
const val PRIORITE_URGENTE = 3

val PRIORITES: List<Pair<Int, String>> = listOf(
    PRIORITE_BASSE to "Basse",
    PRIORITE_NORMALE to "Normale",
    PRIORITE_HAUTE to "Haute",
    PRIORITE_URGENTE to "Urgente"
)

fun libellePriorite(p: Int): String = PRIORITES.firstOrNull { it.first == p }?.second ?: "Normale"

data class Sujet(
    val id: Long = 0,
    val titre: String = "",
    val description: String = "",
    val statut: StatutSujet = StatutSujet.OUVERT,
    val priorite: Int = 1,
    val categorieId: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class Contact(
    val id: Long = 0,
    val nom: String = "",
    val societe: String = "",
    val telephone: String = "",
    val email: String = "",
    val notes: String = ""
)

data class Tache(
    val id: Long = 0,
    val titre: String = "",
    val description: String = "",
    val colonneId: Long = 0,           // 0 = première colonne
    val position: Double = 0.0,        // ordre dans la colonne
    val priorite: Int = 1,
    val echeance: Long? = null,
    val sujetId: Long? = null,
    val contactId: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
)

data class Appel(
    val id: Long = 0,
    val numero: String = "",
    val contactId: Long? = null,
    val sujetId: Long? = null,
    val type: TypeAppel = TypeAppel.AUTRE,
    val date: Long = System.currentTimeMillis(),
    val dureeSec: Long = 0,
    val fichier: String? = null,
    val note: String = ""
)

data class NoteSujet(
    val id: Long = 0,
    val sujetId: Long,
    val texte: String,
    val date: Long = System.currentTimeMillis()
)

/** E-mails et SMS échangés avec un contact. */
enum class Canal(val label: String, val icone: String) {
    EMAIL_RECU("E-mail reçu", "📥"),
    EMAIL_ENVOYE("E-mail envoyé", "📤"),
    SMS_RECU("SMS reçu", "💬"),
    SMS_ENVOYE("SMS envoyé", "✉️");

    val estEmail: Boolean get() = this == EMAIL_RECU || this == EMAIL_ENVOYE
}

data class Echange(
    val id: Long = 0,
    val canal: Canal = Canal.EMAIL_RECU,
    val contactId: Long? = null,
    val sujetId: Long? = null,
    val adresse: String = "",
    val objet: String = "",
    val contenu: String = "",
    val date: Long = System.currentTimeMillis(),
    val messageId: String? = null,
    val compteId: Long? = null          // boîte mail d'où vient / par où est parti l'e-mail
)

/** Pièces du dossier d'un sujet. */
enum class TypeDocument(val label: String, val icone: String) {
    PHOTO("Photo", "🖼"),
    FICHIER("Document", "📄"),
    PIECE_JOINTE("Pièce jointe d'e-mail", "📎")
}

data class Document(
    val id: Long = 0,
    val sujetId: Long? = null,
    val echangeId: Long? = null,
    val tacheId: Long? = null,
    val type: TypeDocument = TypeDocument.FICHIER,
    val nom: String = "",
    val chemin: String = "",
    val mime: String = "",
    val taille: Long = 0,
    val date: Long = System.currentTimeMillis(),
    val note: String = ""
) {
    val estImage: Boolean get() = mime.startsWith("image/")
}

/** Éléments qu'on peut lier à une tâche. */
enum class TypeLien(val label: String) {
    APPEL("Appel"),
    DOCUMENT("Photo / document"),
    ECHANGE("E-mail / SMS")
}

/** Une boîte mail (on peut en avoir plusieurs). */
data class CompteMail(
    val id: Long = 0,
    val nom: String = "",
    val imapHote: String = "",
    val imapPort: Int = 993,
    val smtpHote: String = "",
    val smtpPort: Int = 465,
    val utilisateur: String = "",
    val motDePasse: String = "",
    val auto: Boolean = true,
    val dernierSync: Long = 0,
    val erreur: String? = null
) {
    val libelle: String get() = nom.ifBlank { utilisateur }
    val configure: Boolean
        get() = imapHote.isNotBlank() && smtpHote.isNotBlank() && utilisateur.isNotBlank() && motDePasse.isNotBlank()

    fun config() = ConfigMail(imapHote, imapPort, smtpHote, smtpPort, utilisateur, motDePasse, auto)
}
