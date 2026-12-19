# Projet : Recommandation d'encadrant de mémoire

Ontologie OWL 2 (Protégé + FOAF), moteur d'inférence Jena dans Fuseki, service web Java/Jena.

Le système recommande à chaque étudiant des encadrants de mémoire à partir de ses intérêts, des publications récentes des enseignants, des sujets proposés et des places disponibles. Chaque recommandation est **expliquée** : la publication ou le sujet qui la justifie, et le chemin de domaines qui relie l'enseignant à l'étudiant (compatibilité directe, ou indirecte par un sous-domaine).

**Validation :** le raisonneur OWL de Protégé (HermiT + 9 règles SWRL) et le moteur de règles Jena (48 règles) donnent les mêmes recommandations pour les 8 étudiants et la même expertise pour les 5 enseignants. Les contrôles (règles Jena et SHACL) détectent toutes les erreurs injectées volontairement. Détails dans [`tests/VALIDATION.md`](tests/VALIDATION.md).

![Recommandations pour Amira](captures/1-recommandations-amira-score.png)

## Contenu

```
projet_reco/
├── RecommandationEncadrant.owl      Partie 1 : l'ontologie (à ouvrir dans Protégé)
├── tests/VALIDATION.md              comparaison HermiT / Jena, résultats attendus et obtenus
├── fuseki/                          Partie 3 : moteur d'inférence
│   ├── config-reco.ttl              configuration Fuseki (service « reco »)
│   ├── regles.rules                 48 règles Jena (traduction des règles SWRL + contrôles)
│   ├── contraintes.shacl.ttl        contraintes SHACL (validation en monde fermé)
│   └── RecommandationEncadrant.owl  copie de l'ontologie chargée par Fuseki
├── sparql/                          15 requêtes SPARQL de démonstration (01 à 15)
├── service/                         Partie 2 : service web + interface
│   ├── pom.xml                      dépendances Maven (Apache Jena 5.2.0)
│   └── src/main/
│       ├── java/tn/projet/reco/     ServeurWeb, MoteurOntologie, SourceSparql, Ajouts
│       └── resources/
│           ├── requetes/*.rq        requêtes SPARQL du service
│           └── web/index.html       interface graphique
└── captures/                        captures de l'interface (pour le rapport)
```

## Prérequis

- Java 21 ou plus récent (`java -version`) ; testé avec Java 25
- Maven (`mvn -version`) : https://maven.apache.org/download.cgi ; testé avec Maven 3.10.0
- Apache Jena Fuseki 6.2.0 : https://jena.apache.org/download/ (archive `apache-jena-fuseki-6.2.0.zip`, pas le « source-release »)
- Le service utilise la bibliothèque Apache Jena 5.2.0 : il parle à Fuseki par le protocole SPARQL sur HTTP, les deux versions sont indépendantes.

## 1. Lancer Fuseki (moteur d'inférence)

Décompresser Fuseki, puis depuis son dossier :

```
Windows : fuseki-server.bat --config=C:\chemin\projet_reco\fuseki\config-reco.ttl
Linux   : ./fuseki-server --config=/chemin/projet_reco/fuseki/config-reco.ttl
```

- Interface Fuseki : http://localhost:3030 (jeu de données `/reco`, onglet *query*)
- SPARQL endpoint : http://localhost:3030/reco/sparql

## 2. Lancer le service web

Dans un second terminal, dans le dossier `service` :

```
mvn compile exec:java
```

Puis ouvrir http://localhost:8080

Sans Fuseki (mode local : Jena charge l'ontologie et les règles lui-même) :

```
mvn compile exec:java -Dexec.args="--local"
```

## API REST (réponses au format SPARQL JSON)

| Méthode | Adresse | Rôle |
| --- | --- | --- |
| GET | /api/etudiants | liste des étudiants |
| GET | /api/etudiants/Etu_Amira/profil | intérêts, compétences, classes inférées |
| GET | /api/etudiants/Etu_Amira/recommandations | encadrants et sujets inférés |
| GET | /api/etudiants/Etu_Amira/classement | score et places restantes des encadrants recommandés |
| GET | /api/etudiants/Etu_Amira/explication | preuves de chaque recommandation : publication ou sujet, domaine, compatibilité directe ou indirecte |
| GET | /api/enseignants | grade, laboratoire, expertise inférée |
| GET | /api/controles | incohérences, étudiants sans recommandation |
| GET | /api/domaines | domaines de recherche (listes des formulaires) |
| POST | /api/sparql | requête SELECT libre (corps = texte SPARQL) |
| POST | /api/ajout/etudiant | ajoute un étudiant : prenom, nom, matricule, moyenne, interet (répétable) |
| POST | /api/ajout/publication | ajoute une publication : enseignant, titre, annee, domaine |

## Ajouter des informations (onglet « Ajouter »)

L'onglet « Ajouter » de l'interface propose deux formulaires : **nouvel étudiant** et **nouvelle publication**.

- Le service (`Ajouts.java`) transforme le formulaire en requête **SPARQL UPDATE `INSERT DATA`** et l'envoie à l'endpoint `/reco/update` de Fuseki (ouvert dans `config-reco.ttl`). La requête envoyée est affichée sous le formulaire.
- On n'ajoute que des **faits de base** (profil de l'étudiant, publication). Les recommandations, l'expertise et la disponibilité ne sont jamais saisies : l'ajout passe par le modèle inféré, donc les règles Jena les déduisent aussitôt.
- Les valeurs sont vérifiées comme dans SHACL (moyenne entre 0 et 20, au moins un intérêt, année plausible, enseignant et domaine existants) et les textes sont échappés : l'utilisateur ne peut ni supprimer ni modifier l'ontologie.
- Démonstration : ajouter une publication de 2026 en « Vision par ordinateur » à Pr. Hamdi. Sarra, jusque-là « sans recommandation », reçoit aussitôt Hamdi comme encadrant recommandé ; Youssef aussi (compatibilité indirecte, par l'IA).
- **Les ajouts restent en mémoire** : au redémarrage, Fuseki recharge `RecommandationEncadrant.owl`. Pour un ajout définitif, on le fait dans Protégé.

## Les requêtes SPARQL (dossier sparql/)

| Fichier | Notion SPARQL | Où l'exécuter |
| --- | --- | --- |
| 01 à 10 | SELECT, FILTER, OPTIONAL, UNION, ORDER BY/LIMIT, COUNT/GROUP BY, FILTER NOT EXISTS, inférence, chemin de propriétés | Interface web (onglet « Requête SPARQL », un bouton par requête) ou Fuseki |
| 11 | ASK | Fuseki (http://localhost:3030, onglet query) |
| 12 | CONSTRUCT | Fuseki |
| 14 | Disponibilité calculée (quota − encadrements en cours) | Interface web ou Fuseki |
| 15 | Classement des encadrants recommandés (score) | Interface web ou Fuseki |
| 13 | Explication d'une recommandation (directe ou indirecte) : fait déduit + classe déduite + chemin de propriétés | Interface web (premier bouton) ou Fuseki |

## Validation SHACL (dans Fuseki)

Fuseki lancé, dans PowerShell, depuis le dossier `fuseki` :

```
curl.exe -X POST --data-binary "@contraintes.shacl.ttl" -H "Content-Type: text/turtle" "http://localhost:3030/reco/shacl?graph=default"
```

La réponse est un rapport SHACL : `sh:conforms true` si toutes les contraintes sont respectées.

## Deux copies de l'ontologie

`RecommandationEncadrant.owl` (à la racine, ouvert dans Protégé) et `fuseki/RecommandationEncadrant.owl` (lu par Fuseki) doivent rester identiques : après chaque modification dans Protégé, recopier le fichier dans `fuseki/` et relancer Fuseki.

## Chiffres de l'ontologie

28 classes dans l'espace de noms du projet (+ 4 classes FOAF réutilisées : Person, Organization, Document, Agent), 28 propriétés d'objet, 10 propriétés de données, 48 individus (8 étudiants), 9 règles SWRL. Fuseki : 48 règles Jena.

## Limites connues (prototype local)

- Les ajouts (onglet « Ajouter ») ne sont pas enregistrés dans le fichier OWL : ils disparaissent au redémarrage de Fuseki. L'endpoint `/reco/update` de Fuseki n'a pas d'authentification.
- Le service accepte des requêtes SELECT libres (`POST /api/sparql`) sans limite de durée, et répond `Access-Control-Allow-Origin: *` : acceptable en local, à restreindre en production (délai d'expiration, authentification, origine autorisée).
- Le seuil « publication récente » (2022) est fixé dans l'ontologie.
- `nombreEncadrementsEnCours` est déclaré ; la requête 14 vérifie qu'il est égal au nombre de liens `encadre` réels.

## Si l'ontologie change dans Protégé

Enregistrer en RDF/XML, recopier `RecommandationEncadrant.owl` dans `fuseki/`, puis relancer Fuseki.

## Interface web

- Onglet Recommandations : la fiche de l'étudiant, puis chaque encadrant recommandé, classé par score, avec ses **preuves** (publication récente ou sujet libre) et le chemin de domaines qui le relie à un intérêt de l'étudiant (compatibilité directe, ou indirecte par un sous-domaine).
- Tout ce qui est **surligné en jaune** est déduit par le moteur (encadrant recommandé, classes déduites, expertise, laboratoire), comme les faits inférés dans Protégé.
- Polices Source Sans 3, Source Serif 4 et Source Code Pro (Google Fonts) ; sans connexion Internet, la page utilise les polices du système.

---

*English summary — Thesis-supervisor recommendation system built on the Semantic Web stack. An OWL 2 ontology (Protégé, reusing FOAF) models students, teachers, research domains, publications and proposed topics; 9 SWRL rules infer teacher expertise from recent publications and recommend available supervisors whose expertise matches a student's interests, directly or through sub-domains. The same logic runs as 48 Jena rules inside Apache Jena Fuseki, and both reasoners (HermiT and Jena) give identical results for all 8 students and 5 teachers. A Java/Jena web service exposes a REST API and an interface that ranks recommended supervisors by score and explains each recommendation (supporting publication or topic, domain path). Data quality is checked with Jena rules and SHACL shapes (closed-world validation), and new students or publications can be added through SPARQL UPDATE, with recommendations re-inferred immediately.*
