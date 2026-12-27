# Listes & Notes

Application Android privée pour créer des listes à cocher et des mémos mis en forme, sauvegardés sur un NAS Synology.
Android 8 ou plus récent.

## Installer
1. Sur le téléphone, téléchargez [ListesNotes-1.0.0.apk](https://github.com/eldianel/Listes-Notes/raw/main/ListesNotes-1.0.0.apk) et ouvrez-le.
2. Android demande d'autoriser l'installation depuis cette source : acceptez.

Les versions suivantes s'installent par-dessus sans perdre les notes, à condition d'être signées avec la même clé.

## Préparer le NAS Synology
1. **Centre de paquets** : installez **WebDAV Server**, ouvrez-le et cochez **Activer HTTPS** (port 5006).
2. **Panneau de configuration → Utilisateur et groupe → Avancé** : activez le **service d'accueil de l'utilisateur** pour disposer du dossier `home`.
3. Vérifiez que votre compte a le droit d'utiliser WebDAV (**Privilèges d'application**).
4. Dans l'application : **Paramètres → Connecter mon NAS**, avec par exemple `https://192.168.1.20:5006` et le dossier `home/ListesNotes`.

Si le certificat du NAS n'est pas reconnu, l'application affiche son empreinte et vous demande de l'approuver.
Pour synchroniser hors de chez vous, le NAS doit être joignable depuis Internet ; un VPN est plus sûr que l'ouverture d'un port.

La synchronisation a lieu au lancement (réglable) et avec le bouton de l'accueil. Si une note a changé sur deux appareils, les deux versions sont gardées.

## Notes verrouillées
- Le contenu est chiffré (AES-256-GCM) sur le téléphone et sur le NAS. Le titre, la couleur et la date restent lisibles.
- Une **clé de sécurité** aléatoire, propre au téléphone et jamais envoyée au NAS, s'ajoute au code : une copie des fichiers ne suffit pas pour essayer les codes.
- **Notez cette clé** (Paramètres → Voir ma clé de sécurité). Sans elle, vos notes verrouillées sont illisibles sur un autre téléphone.
- Ajouter une empreinte dans Android annule le déverrouillage par empreinte : il faut alors entrer le code une fois par note.
- Si une note a été synchronisée avant d'être verrouillée, la corbeille, l'historique ou les sauvegardes du NAS peuvent en garder une ancienne copie en clair.

## Compiler
Il faut JDK 17+ et le SDK Android 36.

```bash
./gradlew testDebugUnitTest
```

```bash
./gradlew assembleRelease
```

Pour signer, placez `signing/signing.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) et la clé dans `signing/`. Ce dossier n'est jamais versionné.
