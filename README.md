# DiamondClaim 3.0.0 — Forge 1.20.1

- /claim : un chunk, 10 diamants.
- /claim create base 3 2 : rectangle de 6 chunks, 60 diamants, depuis le chunk actuel vers +X et +Z (est et sud). Dimensions 1 à 16.
- /claim pvp on|off : zone actuelle entière.
- /claim trust Pseudo et /claim untrust Pseudo : zone actuelle entière (joueur connecté).
- /claim zone base pvp on|off ; /claim zone base trust Pseudo ; /claim zone base untrust Pseudo : gestion à distance.
- /claim pvpall on|off ; /claim trustall Pseudo ; /claim untrustall Pseudo : toutes vos zones, toutes dimensions.
- /claim info ; /claim list : noms et chunks.
- /unclaim : supprime toute la zone actuelle, sans remboursement. /claim zone base unclaim : idem à distance.
- /claim admin : un chunk gratuit (OP) ; /claim admin unclaim : suppression administrative de la zone actuelle.

Les anciens chunks sont conservés comme zones individuelles avec leurs membres et leur PvP. Sauvegarder world/data/diamondclaim.dat et le monde avant migration. Les protections Forge de la version 2.1 sont conservées ; TaCZ n'est pas garanti. Compilation via GitHub Actions (Java 17, Gradle 8.1.1). Non testé en jeu.

## Version 3.1
- /claim select : active ou désactive le mode de sélection.
- Hache en bois en main principale : clic gauche sur le premier coin, clic droit sur le second.
- /claim selection : affiche le nombre de chunks et le prix.
- /claim create NOM : achète la sélection (10 diamants/chunk, maximum 16 x 16).
- /claim admin create NOM : sélection gratuite pour OP.
- /claim rename NOM : renomme la zone actuelle.
- Les commandes 3.0 restent disponibles. La sélection est temporaire et disparaît après achat ou déconnexion.
- Sauvegarder le monde avant remplacement. Compilation et tests en jeu nécessaires. Les protections TaCZ/God Wand ne sont pas garanties.
