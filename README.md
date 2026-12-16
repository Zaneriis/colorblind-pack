# Colorblind Pack

Packs de textures Minecraft aidant les joueurs daltoniens à distinguer les laines et les bétons.

## Packs générés

| Pack | Contenu | Fichier |
| --- | --- | --- |
| Wool | Laines uniquement | `colorblind-wool-v<version>.zip` |
| Concrete | Bétons uniquement | `colorblind-concrete-v<version>.zip` |
| All | Laines + bétons | `colorblind-all-v<version>.zip` |

Chaque release GitHub publie les trois archives ZIP, le plugin `colorblindpack-v<version>.jar` ainsi que les fichiers `SHA256SUMS.txt` et `SHA1SUMS.txt`.

## Plugin Paper

Le plugin `plugin/` cible Paper `26.3` (Java 25). Il ajoute la commande :

```
/cbpack <joueur> <wool|concrete|all|clear>
```

- `wool`, `concrete` ou `all` résout le pack correspondant depuis la dernière release GitHub et l'ajoute en surcouche des packs du joueur via `Player#addResourcePack`.
- `clear` retire les packs Colorblind du joueur.
- La sélection est mémorisée et réappliquée à la reconnexion (`persist-on-rejoin`).
- `/cbpack reload` recharge la configuration.
- Permission : `colorblindpack.use` (op par défaut), `colorblindpack.reload` pour le reload.

Configuration du plugin (`plugins/ColorblindPack/config.yml`) : dépôt GitHub (`github.repository`), jeton optionnel (`github.token`), surcharges d'URL/SHA-1 par pack (`packs.<nom>.url` / `sha1`), forçage du pack (`resource-pack.force`) et messages.

Compilation locale :

```bash
mvn -B -f plugin/pom.xml package -Drevision=1.0.0
```

## Structure du dépôt

```
packs/
  wool/       # sources du pack laines (pack.mcmeta, pack.png, assets/)
  concrete/   # sources du pack bétons (pack.mcmeta, pack.png, assets/)
plugin/       # plugin Paper (Maven, Java 25)
packs.json    # définition des packs sources et des variantes à publier
VERSION       # version courante (semver), utilisée pour taguer et nommer les releases
scripts/build.py
```

## Ajouter des textures

1. Ajouter les fichiers PNG dans `packs/<pack>/assets/minecraft/textures/...`.
2. Mettre à jour la description dans `packs/<pack>/pack.mcmeta` si nécessaire.
3. Tester localement : `python scripts/build.py`
4. Incrémenter `VERSION` (ex. `1.0.1`).
5. Committer et pousser sur `main`.

Le workflow `Release packs` détecte que le tag `v<version>` n'existe pas encore, construit les trois packs, crée le tag et publie la release GitHub avec les archives.

## Ajouter un nouveau type de pack

1. Créer `packs/<nom>/` avec `pack.mcmeta`, `pack.png` et `assets/`.
2. Déclarer le pack dans `packs.json` sous `packs`.
3. Ajouter les variantes souhaitées dans `packs.json` sous `releases` (une variante peut combiner plusieurs packs ; en cas de conflit de fichier, le build échoue).
4. Incrémenter `VERSION`, committer et pousser.

## Commandes utiles

```bash
# Construire les packs localement dans dist/
python scripts/build.py

# Construire avec une version précise
python scripts/build.py --version 1.2.0

# Reconstruire/réécrire manuellement la release d'une version
gh workflow run release.yml -f version=1.0.0 -f force=true

# Publier une release depuis un tag existant
git tag v1.0.1 && git push origin v1.0.1
```
