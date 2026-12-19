# Validation du projet : résultats attendus et obtenus

Toutes les valeurs « obtenues » ci-dessous ont été mesurées sur la version finale de l'ontologie
(`RecommandationEncadrant.owl`, 1 209 triplets, 48 individus dont 8 étudiants) et des règles (`fuseki/regles.rules`, 48 règles).

## 1. Les deux moteurs donnent les mêmes recommandations

- **HermiT** : raisonneur OWL 2 de Protégé (axiomes OWL + 9 règles SWRL).
- **Jena** : `GenericRuleReasoner`, le moteur utilisé par Fuseki (48 règles qui traduisent les axiomes et les règles SWRL).

| Étudiant | Encadrants recommandés : HermiT | Encadrants recommandés : Jena | Sujets prioritaires : HermiT | Sujets prioritaires : Jena | Concordance |
| --- | --- | --- | --- | --- | --- |
| Amira | Trabelsi, Ben Salah | Trabelsi, Ben Salah | OntologieCovid | OntologieCovid | oui |
| Mehdi | Trabelsi | Trabelsi | aucun | aucun | oui |
| Nour | Hamdi | Hamdi | IDSApprentissage | IDSApprentissage | oui |
| Sarra | aucun | aucun | SuiviDrones | SuiviDrones | oui |
| Youssef | Ben Salah | Ben Salah | DiagnosticIRM, SuiviDrones | DiagnosticIRM, SuiviDrones | oui |
| Ines, Omar, Rania (déjà encadrés par Gharbi) | aucun (Gharbi potentiel) | aucun (Gharbi potentiel) | aucun (SuiviDrones recommandé) | aucun (SuiviDrones recommandé) | oui |

Expertise déduite (règle R1 + chaînes OWL 2), identique des deux côtés :

| Enseignant | Expertise déduite |
| --- | --- |
| Trabelsi | Ontologies, Graphes de connaissances, Web sémantique |
| Gharbi | Vision par ordinateur, Intelligence artificielle |
| Ben Salah | Apprentissage profond, Traitement automatique du langage, Apprentissage automatique, Intelligence artificielle |
| Hamdi | aucune (sa seule publication date de 2019) |
| Jlassi | aucune (pas de publication) |

**Résultat : 8 étudiants sur 8 identiques, 5 enseignants sur 5 identiques.**

La disponibilité est déduite différemment par les deux moteurs, mais avec le même résultat : HermiT lit la valeur déclarée `aPlacesDisponibles` (OWL ne sait pas comparer deux valeurs d'un même individu), Jena la calcule (`nombreEncadrementsEnCours < nombreMaxEncadrements`, règle `def_disponible`). Les contrôles `ctrl_quota` et SHACL garantissent que les deux sont égales.

Comment le refaire : dans Protégé, lancer HermiT et lire les faits en jaune de chaque étudiant ;
dans Fuseki, exécuter `sparql/08_inference_recommandation.rq` et `sparql/09_inference_expertise.rq`.

## 2. Résultat attendu et résultat obtenu, cas par cas

| Cas testé | Raisonnement attendu | Attendu | Obtenu |
| --- | --- | --- | --- |
| Amira (intérêts : Ontologies, TAL) | Trabelsi publie en Ontologies (2023), Ben Salah en TAL (2025), tous deux disponibles | 2 encadrants | Trabelsi, Ben Salah ✔ |
| Classement pour Amira | Trabelsi : 1 publication + 1 sujet libre, tous deux directs (2 + 2) ; Ben Salah : 1 publication directe (2) | Trabelsi 4, Ben Salah 2 | 4 et 2 ✔ (deux moteurs SPARQL) |
| Classement pour Youssef | Ben Salah : 2 publications + 1 sujet, tous indirects (1 + 1 + 1) | 3 | 3 ✔ |
| Youssef (intérêt : IA), compatibilité **indirecte** | Ben Salah publie en Apprentissage profond et TAL, sous-domaines de l'IA | Ben Salah | Ben Salah, « indirecte » ✔ |
| Youssef et Dr. Gharbi | Gharbi est expert en IA mais encadre déjà Ines, Omar et Rania (3 sur 3) | potentiel, pas recommandé | potentiel seulement ✔ |
| Nour (intérêt : Sécurité) | Hamdi n'a pas de publication récente, mais propose un sujet libre en sécurité (R5) | Hamdi | Hamdi ✔ |
| Sarra (intérêt : Vision) | Le seul expert, Gharbi, est complet | aucune recommandation, classée « sans recommandation » | idem ✔ |
| Mehdi, laboratoire | Encadré par Trabelsi, membre de l'équipe Web sémantique, qui fait partie du LISA | rattaché au LISA | LISA ✔ |
| Disponibilité calculée (requête 14) | liens `encadre` réels comptés (COUNT) = encadrements déclarés, et places restantes > 0 ⇔ disponible déclaré | 5 enseignants cohérents (Gharbi : 3 liens, 3 déclarés, 0 place) | 5 cohérents ✔ |
| Étudiants déjà encadrés | Ines, Omar, Rania ne doivent pas être signalés « sans recommandation » | absents de l'onglet Contrôles | absents ✔ |
| Contrôles sur les vraies données | aucune donnée fausse | 0 incohérence | 0 ✔ |

## 3. Les contrôles détectent les erreurs (tests par injection)

On ajoute volontairement des erreurs à une copie des données, puis on vérifie qu'elles sont signalées.

| Erreur injectée | Règles Jena (onglet Contrôles) | SHACL (`contraintes.shacl.ttl`) |
| --- | --- | --- |
| Sujet sans enseignant proposant | détectée | détectée |
| Enseignant sans disponibilité renseignée | détectée | détectée |
| Étudiant avec 3 encadrants | détectée | détectée |
| Moyenne de 22 | détectée | détectée |
| Gharbi déclaré complet avec 1 encadrement sur 3 | détectée | — (cas couvert par la règle) |
| Gharbi avec 4 encadrements pour un quota de 3 | — | détectée (`sh:lessThanOrEquals`) |

Sur les vraies données : 0 incohérence côté Jena, et le rapport SHACL dit « conforme ».

## 4. Vérifications OWL

- HermiT : ontologie **cohérente**, aucune classe insatisfiable.
- Les règles SWRL sont **DL-safe** : elles ne s'appliquent qu'aux individus nommés, ce qui garde le raisonnement décidable.
- Les propriétés rendues non simples par la transitivité ou les chaînes (`estSousDomaineDe`, `aExpertiseEn`, `porteSur`, `appartientAuLaboratoire`) ne sont utilisées dans aucune restriction de cardinalité, comme l'exige OWL 2 DL.
