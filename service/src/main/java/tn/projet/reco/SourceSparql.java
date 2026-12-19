package tn.projet.reco;

/**
 * Ce que le service web attend du moteur : exécuter une requête SPARQL SELECT
 * et rendre le résultat au format standard « SPARQL 1.1 Query Results JSON ».
 */
public interface SourceSparql {

    /** Exécute une requête SELECT ; lève IllegalArgumentException si elle est invalide. */
    String executerJSON(String requeteSparql);

    /** Exécute une requête SPARQL UPDATE (INSERT DATA), utilisée par l'onglet « Ajouter ». */
    void executerMiseAJour(String miseAJour);

    /** Phrase affichée dans l'interface (« Fuseki : http://… » ou « Jena local »). */
    String description();
}
