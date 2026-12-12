# Live TV · Guide local

Cette extension nécessite Nuvio Modular GitHub Full avec le SDK 1.2, un APK de débogage, le profil principal, ADB et Python 3.11 ou plus récent. Les scripts Windows sont dans l’archive locale des extensions. Aucun dépôt distant ni compte Nuvio ne sont nécessaires.

## Installation

1. Installez l’APK compatible avec votre TV. Ouvrez Nuvio et choisissez le profil principal.
2. Décompressez l’archive, ouvrez PowerShell dans le dossier extrait et remplacez SERIAL par l’identifiant affiché par `adb devices`.
3. Lancez `.\stage-tv.ps1 -Serial SERIAL -Package iptv`.
4. Sur la TV, choisissez **Extensions → Review package from ADB**. Vérifiez les permissions puis confirmez l’installation ou la mise à jour de **Live TV**.
5. Choisissez une méthode d’import ci-dessous. Utilisez uniquement les sources auxquelles vous avez accès.

## Liste locale et guide facultatif

```powershell
python .\import_iptv.py --m3u "C:\TV\chaines.m3u" --xmltv "C:\TV\guide.xml.gz" --serial SERIAL
```

Omettez `--xmltv` en l’absence de guide. Pour une URL HTTPS privée, utilisez `--m3u -` ou `--xmltv -` puis collez l’adresse à l’invite masquée. Sans `--serial`, l’outil valide et compte les chaînes sans transfert.

## Xtream

```powershell
python .\import_iptv.py --xtream --serial SERIAL
```

Saisissez le serveur HTTPS, puis le nom de compte et le mot de passe aux invites masquées. Python demande au fournisseur une liste M3U Plus avec sortie HLS via `get.php` et un guide via `xmltv.php`. Si le fournisseur ne propose pas de guide compatible, ajoutez `--no-guide`. Pas de catalogue VOD ni de séries Xtream. N’envoyez jamais vos identifiants dans le chat.

## Sur la TV

Dans **Extensions → Installed**, descendez à **Live TV → Import media library**. Vérifiez les domaines et le nombre de chaînes, puis choisissez **Replace library**. Ouvrez **Live TV**. Sans import, deux exemples de test restent disponibles.

- **Groups** sélectionne un groupe. **Favorites** limite la liste aux favoris. La recherche se trouve après les chaînes. **Clear filters** réinitialise les filtres.
- **Play** ouvre la chaîne. Les touches chaîne +/− et les boutons **Next** et **Previous** parcourent la sélection filtrée, y compris les autres pages. Avec une seule chaîne, ces boutons sont masqués.
- **Refresh guide** recalcule les programmes en cours et à venir depuis les données déjà importées. Relancez le script puis confirmez le remplacement pour renouveler les données. **Clear library** retire la liste du profil. La désinstallation supprime aussi les préférences.

## Limites et confidentialité

- Une liste par profil et extension. Jusqu’à 5 000 chaînes, 12 domaines, 8 Mio après conversion, 256 favoris. Seuls les premiers résultats et favoris sont indexés dans la recherche globale et l’accueil. La recherche interne couvre la liste complète.
- M3U UTF-8 avec EXTINF, URL HTTPS absolue sur le port 443, sans redirection. HLS si le chemin finit par .m3u8, sinon lecture progressive. Les segments doivent rester sur le domaine du flux. Les serveurs HTTP, les adresses privées et les en-têtes personnalisés sont exclus.
- Guide XMLTV ou gzip, sans DTD, correspondance exacte entre tvg-id et channel, horaires de début et de fin avec secondes. Jusqu’à 24 programmes par chaîne dans les prochaines 24 h, dont quatre affichés à la fois. Entrées limitées à 32 Mio pour la liste et 64 Mio pour le guide décompressé.
- Le transfert ADB écrit temporairement la liste en clair dans le cache privé de l’application. La TV retire ce fichier à la lecture pour confirmation et chiffre la bibliothèque conservée avec Android Keystore. Terminez l’import sur un appareil de confiance. Les URL peuvent contenir des identifiants. Ne partagez ni les fichiers privés ni les journaux de diagnostic.
- Le script JavaScript reçoit les titres, groupes, horaires et identifiants opaques. Les titres du catalogue et les identifiants favoris peuvent être conservés séparément. Un APK de débogage reste accessible à un poste ADB autorisé.
