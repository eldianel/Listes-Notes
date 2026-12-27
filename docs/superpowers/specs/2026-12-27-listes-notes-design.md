# Listes & Notes — conception

**But :** application Android privée (pas de Play Store), en français, pour des listes à cocher et des mémos mis en forme, sauvegardés sur le NAS Synology de l'utilisateur.

## Approches étudiées pour la sauvegarde
- **WebDAV vers le NAS (retenu par l'utilisateur)** : aucun tiers, il faut activer le paquet « WebDAV Server ».
- Google Drive : simple à connecter, mais déclaration de l'application chez Google.

## Décisions
- Kotlin + Jetpack Compose, Android 8 (API 26) minimum, fonctionne hors ligne.
- Un fichier JSON par note, écriture atomique, sauvegarde à chaque modification.
- **Accueil :** nom à gauche ; synchronisation puis réglages à droite ; « + » en bas à droite, loupe à sa gauche. Quatre affichages (liste courte à 28 caractères, détail, 3 colonnes / 5 lignes, 2 colonnes / 8 lignes). Tri : alphabétique, couleur, mémos d'abord, listes d'abord. Recherche sans tenir compte des accents.
- **Listes :** appui = rayer ; appui long = éditer, supprimer, insérer en bas, copier ; poignée = déplacer.
- **Mémos :** champ de texte natif Android ; la sélection fait apparaître gras, italique, souligné, barré, couleur. Collage en texte brut.
- **Verrouillage :** code de 4 à 12 chiffres par note. Contenu chiffré (AES-256-GCM) par une clé propre à la note, elle-même protégée par le code (PBKDF2) et par l'empreinte (Android Keystore). Titre et couleur restent visibles. La note se reverrouille à la fermeture ou après une minute hors de l'application.
- **Clé de sécurité :** secret aléatoire de 128 bits, chiffré par l'Android Keystore, jamais envoyé au NAS. Il est combiné au code : une copie des fichiers (téléphone ou NAS) ne permet donc pas d'essayer les codes. Pour lire les notes verrouillées sur un autre téléphone, il faut y saisir cette clé, visible dans les paramètres.
- **Couleurs :** 21 couleurs communes, modifiables ; une note mémorise le numéro de la couleur.
- **Synchronisation :** au lancement (option) ou par le bouton. Conflit : les deux versions sont gardées. Suppression propagée par un marqueur ; une modification l'emporte sur une suppression.
- **NAS :** HTTPS conseillé ; un certificat auto-signé peut être approuvé après affichage de son empreinte ; HTTP accepté avec avertissement. Mot de passe chiffré dans le téléphone.

## Hors périmètre
Partage entre utilisateurs, rappels, images, synchronisation des réglages.
