package tn.projet.reco;

import java.text.Normalizer;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Onglet « Ajouter » : transforme un formulaire en requête SPARQL UPDATE (INSERT DATA).
 *
 * Pourquoi la requête est construite ici, et pas par la page web :
 *  - l'utilisateur ne peut ajouter que des faits prévus (un étudiant, une publication),
 *    jamais supprimer ou modifier l'ontologie ;
 *  - chaque valeur est vérifiée (mêmes contraintes que le fichier SHACL) ;
 *  - les identifiants et les domaines sont contrôlés par expression régulière, et les
 *    textes sont échappés : pas d'injection SPARQL possible.
 *
 * On n'ajoute que des FAITS DE BASE (le profil de l'étudiant, la publication).
 * Les recommandations, l'expertise et la disponibilité ne sont jamais écrites :
 * c'est le moteur de règles qui les déduit aussitôt.
 */
public final class Ajouts {

    static final String PREFIXES = """
            PREFIX u:    <http://www.semanticweb.org/projet/recommandation-encadrant#>
            PREFIX foaf: <http://xmlns.com/foaf/0.1/>
            PREFIX rdfs: <http://www.w3.org/2000/01/rdf-schema#>
            PREFIX owl:  <http://www.w3.org/2002/07/owl#>
            PREFIX xsd:  <http://www.w3.org/2001/XMLSchema#>
            """;

    private static final Pattern ID_DOMAINE = Pattern.compile("^Dom_[A-Za-z0-9_]+$");
    private static final Pattern ID_ENSEIGNANT = Pattern.compile("^[A-Za-z]+_[A-Za-z0-9_]+$");

    private Ajouts() { }

    /** INSERT DATA pour un nouvel étudiant inscrit au Master de recherche en IA. */
    public static String etudiant(String id, Map<String, List<String>> f) {
        String prenom = texte(f, "prenom", "le prénom");
        String nom = texte(f, "nom", "le nom");
        String matricule = texte(f, "matricule", "le matricule");
        double moyenne = nombre(f, "moyenne", "la moyenne");
        if (moyenne < 0 || moyenne > 20) {
            throw new IllegalArgumentException("La moyenne doit être comprise entre 0 et 20.");
        }
        List<String> interets = f.getOrDefault("interet", List.of());
        if (interets.isEmpty()) {
            throw new IllegalArgumentException("Choisissez au moins un domaine d'intérêt.");
        }
        StringBuilder b = new StringBuilder(PREFIXES).append("INSERT DATA {\n");
        b.append("  u:").append(id).append(" a owl:NamedIndividual, u:Etudiant ;\n");
        b.append("    rdfs:label ").append(litteral(prenom + " " + nom)).append(" ;\n");
        b.append("    foaf:givenName ").append(litteral(prenom)).append(" ;\n");
        b.append("    foaf:familyName ").append(litteral(nom)).append(" ;\n");
        b.append("    u:matricule ").append(litteral(matricule)).append(" ;\n");
        b.append("    u:moyenneGenerale \"").append(moyenne).append("\"^^xsd:decimal ;\n");
        b.append("    u:estInscritDans u:Master_Recherche_IA");
        for (String d : interets) {
            b.append(" ;\n    foaf:topic_interest u:").append(domaine(d));
        }
        return b.append(" .\n}\n").toString();
    }

    /** INSERT DATA pour une nouvelle publication d'un enseignant existant. */
    public static String publication(String id, Map<String, List<String>> f) {
        String enseignant = premier(f, "enseignant");
        if (!ID_ENSEIGNANT.matcher(enseignant).matches()) {
            throw new IllegalArgumentException("Enseignant inconnu : " + enseignant);
        }
        String titre = texte(f, "titre", "le titre");
        int annee = (int) nombre(f, "annee", "l'année");
        int maintenant = Year.now().getValue();
        if (annee < 1950 || annee > maintenant + 1) {
            throw new IllegalArgumentException("L'année doit être comprise entre 1950 et " + (maintenant + 1) + ".");
        }
        String domaine = domaine(premier(f, "domaine"));
        return PREFIXES + "INSERT DATA {\n"
                + "  u:" + id + " a owl:NamedIndividual, u:Publication ;\n"
                + "    rdfs:label " + litteral(titre) + " ;\n"
                + "    u:titre " + litteral(titre) + " ;\n"
                + "    u:anneePublication \"" + annee + "\"^^xsd:integer ;\n"
                + "    u:aPourDomaine u:" + domaine + " .\n"
                + "  u:" + enseignant + " foaf:made u:" + id + " .\n"
                + "}\n";
    }

    /** Identifiant lisible tiré d'un texte : « Sami » -> Etu_Sami, « Graphes et RAG » -> Pub_GraphesEtRAG. */
    public static String identifiant(String prefixe, String texte) {
        String sansAccents = Normalizer.normalize(texte, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        StringBuilder b = new StringBuilder(prefixe).append('_');
        int mots = 0;
        for (String mot : sansAccents.split("[^A-Za-z0-9]+")) {
            if (mot.isEmpty() || mots == 4) continue;
            b.append(Character.toUpperCase(mot.charAt(0))).append(mot.substring(1));
            mots++;
        }
        if (mots == 0) b.append("Nouveau");
        return b.toString();
    }

    // ---------------------------------------------------------------- vérifications

    /** Valeur d'un champ, ou chaîne vide (pour fabriquer l'identifiant avant la vérification). */
    public static String texteOuVide(Map<String, List<String>> f, String champ) {
        return premier(f, champ);
    }

    private static String premier(Map<String, List<String>> f, String champ) {
        List<String> v = f.get(champ);
        return v == null || v.isEmpty() ? "" : v.get(0).trim();
    }

    private static String texte(Map<String, List<String>> f, String champ, String nomChamp) {
        String v = premier(f, champ);
        if (v.isEmpty()) throw new IllegalArgumentException("Indiquez " + nomChamp + ".");
        if (v.length() > 200) throw new IllegalArgumentException("Texte trop long : " + nomChamp + ".");
        return v;
    }

    private static double nombre(Map<String, List<String>> f, String champ, String nomChamp) {
        try {
            return Double.parseDouble(premier(f, champ).replace(',', '.'));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Nombre invalide pour " + nomChamp + ".");
        }
    }

    private static String domaine(String d) {
        if (!ID_DOMAINE.matcher(d).matches()) throw new IllegalArgumentException("Domaine inconnu : " + d);
        return d;
    }

    /** Littéral SPARQL entre guillemets, avec échappement des caractères spéciaux. */
    static String litteral(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                default -> b.append(c);
            }
        }
        return b.append('"').toString();
    }
}
