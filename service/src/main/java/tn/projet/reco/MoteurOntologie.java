package tn.projet.reco;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.apache.jena.query.Query;
import org.apache.jena.query.QueryExecution;
import org.apache.jena.query.QueryExecutionFactory;
import org.apache.jena.query.QueryFactory;
import org.apache.jena.query.QueryParseException;
import org.apache.jena.query.ResultSetFormatter;
import org.apache.jena.rdf.model.InfModel;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdfconnection.RDFConnection;
import org.apache.jena.rdfconnection.RDFConnectionRemote;
import org.apache.jena.reasoner.rulesys.GenericRuleReasoner;
import org.apache.jena.reasoner.rulesys.Rule;
import org.apache.jena.riot.RDFDataMgr;
import org.apache.jena.update.UpdateAction;
import org.apache.jena.update.UpdateFactory;
import org.apache.jena.update.UpdateRequest;

/**
 * Interfaçage avec Apache Jena. Deux modes :
 *  - FUSEKI : les requêtes partent vers le serveur Fuseki (SPARQL endpoint),
 *             qui applique lui-même le moteur de règles (partie 3).
 *  - LOCAL  : Jena charge l'ontologie et les règles dans ce programme
 *             (utile quand Fuseki n'est pas lancé).
 */
public class MoteurOntologie implements SourceSparql {

    private final String urlFuseki;   // null en mode local
    private final InfModel modeleLocal; // null en mode Fuseki

    private MoteurOntologie(String urlFuseki, InfModel modeleLocal) {
        this.urlFuseki = urlFuseki;
        this.modeleLocal = modeleLocal;
    }

    /** Mode Fuseki, par exemple http://localhost:3030/reco */
    public static MoteurOntologie fuseki(String urlFuseki) {
        return new MoteurOntologie(urlFuseki, null);
    }

    /** Mode local : ontologie OWL (RDF/XML) + fichier de règles Jena. */
    public static MoteurOntologie local(String fichierOwl, String fichierRegles) {
        Model base = RDFDataMgr.loadModel(fichierOwl);
        List<Rule> regles = Rule.rulesFromURL(fichierRegles);
        GenericRuleReasoner raisonneur = new GenericRuleReasoner(regles);
        InfModel inf = ModelFactory.createInfModel(raisonneur, base);
        inf.prepare(); // calcule toutes les inférences en chaînage avant
        System.out.println("Jena local : " + base.size() + " triplets de base, "
                + regles.size() + " règles, " + inf.size() + " triplets après inférence");
        return new MoteurOntologie(null, inf);
    }

    @Override
    public String executerJSON(String requeteSparql) {
        Query requete;
        try {
            requete = QueryFactory.create(requeteSparql);
        } catch (QueryParseException e) {
            throw new IllegalArgumentException("Requête SPARQL invalide : " + e.getMessage());
        }
        if (!requete.isSelectType()) {
            throw new IllegalArgumentException("Seules les requêtes SELECT sont acceptées.");
        }
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        if (urlFuseki != null) {
            try (RDFConnection connexion = RDFConnection.connect(urlFuseki);
                 QueryExecution execution = connexion.query(requete)) {
                ResultSetFormatter.outputAsJSON(sortie, execution.execSelect());
            }
        } else {
            synchronized (modeleLocal) { // un InfModel n'est pas sûr en accès concurrent
                try (QueryExecution execution = QueryExecutionFactory.create(requete, modeleLocal)) {
                    ResultSetFormatter.outputAsJSON(sortie, execution.execSelect());
                }
            }
        }
        return sortie.toString(StandardCharsets.UTF_8);
    }

    /**
     * Ajout de faits. En mode Fuseki, la requête part vers l'endpoint /update du service ;
     * dans les deux modes, l'ajout passe par le modèle INFÉRÉ, donc les règles Jena
     * s'appliquent aussitôt aux nouveaux faits (chaînage avant incrémental).
     */
    @Override
    public void executerMiseAJour(String miseAJour) {
        UpdateRequest requete;
        try {
            requete = UpdateFactory.create(miseAJour);
        } catch (QueryParseException e) {
            throw new IllegalArgumentException("Mise à jour SPARQL invalide : " + e.getMessage());
        }
        if (urlFuseki != null) {
            // L'endpoint de mise à jour s'appelle "update" dans config-reco.ttl :
            // on le nomme explicitement (http://localhost:3030/reco/update).
            try (RDFConnection connexion = RDFConnectionRemote.newBuilder()
                    .destination(urlFuseki)
                    .updateEndpoint("update")
                    .build()) {
                connexion.update(requete);
            }
        } else {
            synchronized (modeleLocal) {
                UpdateAction.execute(requete, modeleLocal);
            }
        }
    }

    @Override
    public String description() {
        return urlFuseki != null ? "Fuseki : " + urlFuseki : "Jena local (sans Fuseki)";
    }
}
