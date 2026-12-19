package tn.projet.reco;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * Service web REST + interface graphique.
 *
 *   GET  /                                   page web (index.html)
 *   GET  /api/info                           mode du moteur
 *   GET  /api/etudiants                      liste des étudiants
 *   GET  /api/etudiants/{id}/profil          intérêts, compétences, classes inférées
 *   GET  /api/etudiants/{id}/recommandations encadrants et sujets inférés
 *   GET  /api/etudiants/{id}/classement      score des encadrants recommandés
 *   GET  /api/etudiants/{id}/explication     preuves de chaque recommandation (publication, sujet, domaine)
 *   GET  /api/enseignants                    grade, laboratoire, expertise inférée
 *   GET  /api/controles                      incohérences + étudiants sans recommandation
 *   GET  /api/domaines                       domaines de recherche (formulaires)
 *   POST /api/sparql                         requête SELECT libre (corps = texte SPARQL)
 *   POST /api/ajout/etudiant                 ajoute un étudiant (formulaire -> INSERT DATA)
 *   POST /api/ajout/publication              ajoute une publication à un enseignant
 *
 * Les réponses /api sont au format SPARQL JSON, sauf les erreurs et les ajouts
 * ({"id": ..., "requete": texte de la requête SPARQL UPDATE envoyée}).
 *
 * Lancement :
 *   java ... ServeurWeb                         -> Fuseki sur http://localhost:3030/reco
 *   java ... ServeurWeb --fuseki URL            -> autre adresse Fuseki
 *   java ... ServeurWeb --local [owl] [regles]  -> Jena local, sans Fuseki
 *   option --port N (8080 par défaut)
 */
public class ServeurWeb {

    private static final Pattern ROUTE_ETUDIANT =
            Pattern.compile("^/api/etudiants/([A-Za-z0-9_]+)/(profil|recommandations|classement|explication)$");

    private final SourceSparql moteur;

    public ServeurWeb(SourceSparql moteur) {
        this.moteur = moteur;
    }

    public static void main(String[] args) throws IOException {
        String urlFuseki = "http://localhost:3030/reco";
        String owl = "../fuseki/RecommandationEncadrant.owl";
        String regles = "../fuseki/regles.rules";
        boolean local = false;
        int port = 8080;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--fuseki" -> urlFuseki = args[++i];
                case "--port" -> port = Integer.parseInt(args[++i]);
                case "--local" -> {
                    local = true;
                    if (i + 2 < args.length && !args[i + 1].startsWith("--")) {
                        owl = args[++i];
                        regles = args[++i];
                    }
                }
                default -> System.err.println("Option ignorée : " + args[i]);
            }
        }
        SourceSparql moteur = local ? MoteurOntologie.local(owl, regles) : MoteurOntologie.fuseki(urlFuseki);
        new ServeurWeb(moteur).demarrer(port);
    }

    public void demarrer(int port) throws IOException {
        HttpServer serveur = HttpServer.create(new InetSocketAddress(port), 0);
        serveur.createContext("/", this::router);
        serveur.setExecutor(Executors.newFixedThreadPool(4));
        serveur.start();
        System.out.println("Interface : http://localhost:" + port + "   (" + moteur.description() + ")");
    }

    private void router(HttpExchange ex) throws IOException {
        String chemin = ex.getRequestURI().getPath();
        String methode = ex.getRequestMethod();
        try {
            if (chemin.equals("/") || chemin.equals("/index.html")) {
                envoyer(ex, 200, "text/html; charset=utf-8", ressource("/web/index.html"));
            } else if (chemin.equals("/api/info")) {
                envoyerJson(ex, 200, "{\"moteur\":\"" + echapper(moteur.description()) + "\"}");
            } else if (chemin.equals("/api/etudiants")) {
                envoyerJson(ex, 200, moteur.executerJSON(requete("etudiants", null)));
            } else if (chemin.equals("/api/enseignants")) {
                envoyerJson(ex, 200, moteur.executerJSON(requete("enseignants", null)));
            } else if (chemin.equals("/api/controles")) {
                envoyerJson(ex, 200, moteur.executerJSON(requete("controles", null)));
            } else if (chemin.equals("/api/domaines")) {
                envoyerJson(ex, 200, moteur.executerJSON(requete("domaines", null)));
            } else if (chemin.equals("/api/ajout/etudiant") && methode.equals("POST")) {
                ajouterEtudiant(ex);
            } else if (chemin.equals("/api/ajout/publication") && methode.equals("POST")) {
                ajouterPublication(ex);
            } else if (chemin.equals("/api/sparql") && methode.equals("POST")) {
                String sparql = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                envoyerJson(ex, 200, moteur.executerJSON(sparql));
            } else {
                Matcher m = ROUTE_ETUDIANT.matcher(chemin);
                if (m.matches()) {
                    // l'identifiant est validé par l'expression régulière : pas d'injection SPARQL
                    envoyerJson(ex, 200, moteur.executerJSON(requete(m.group(2), m.group(1))));
                } else {
                    envoyerJson(ex, 404, erreur("Ressource introuvable : " + chemin));
                }
            }
        } catch (IllegalArgumentException e) {
            envoyerJson(ex, 400, erreur(e.getMessage()));
        } catch (Exception e) {
            envoyerJson(ex, 502, erreur("Le moteur ne répond pas (" + moteur.description()
                    + "). Fuseki est-il lancé ? Détail : " + e.getMessage()));
        }
    }

    // ---------------------------------------------------------------- onglet « Ajouter »

    private void ajouterEtudiant(HttpExchange ex) throws IOException {
        Map<String, List<String>> f = formulaire(ex);
        String id = identifiantLibre(Ajouts.identifiant("Etu", Ajouts.texteOuVide(f, "prenom")));
        for (String d : f.getOrDefault("interet", List.of())) verifierClasse(d, "DomaineRecherche", "Domaine inconnu");
        String miseAJour = Ajouts.etudiant(id, f);
        moteur.executerMiseAJour(miseAJour);
        envoyerJson(ex, 200, reponseAjout(id, miseAJour));
    }

    private void ajouterPublication(HttpExchange ex) throws IOException {
        Map<String, List<String>> f = formulaire(ex);
        String id = identifiantLibre(Ajouts.identifiant("Pub", Ajouts.texteOuVide(f, "titre")));
        verifierClasse(Ajouts.texteOuVide(f, "enseignant"), "Enseignant", "Enseignant inconnu");
        verifierClasse(Ajouts.texteOuVide(f, "domaine"), "DomaineRecherche", "Domaine inconnu");
        String miseAJour = Ajouts.publication(id, f);
        moteur.executerMiseAJour(miseAJour);
        envoyerJson(ex, 200, reponseAjout(id, miseAJour));
    }

    /** Ajoute 2, 3… à l'identifiant s'il est déjà pris (Etu_Sami, Etu_Sami2…). */
    private String identifiantLibre(String base) throws IOException {
        String id = base;
        for (int n = 2; !lignesVides(moteur.executerJSON(requete("existe", null).replace("%ID%", id))); n++) {
            id = base + n;
        }
        return id;
    }

    /** Refuse l'ajout si l'individu cité n'existe pas dans l'ontologie avec la bonne classe. */
    private void verifierClasse(String id, String classe, String message) throws IOException {
        if (!id.matches("[A-Za-z0-9_]+")
                || lignesVides(moteur.executerJSON(requete("estDeClasse", null)
                        .replace("%ID%", id).replace("%CLASSE%", classe)))) {
            throw new IllegalArgumentException(message + " : " + id);
        }
    }

    private static boolean lignesVides(String json) {
        return json.replaceAll("\\s", "").contains("\"bindings\":[]");
    }

    private static String reponseAjout(String id, String miseAJour) {
        return "{\"id\":\"" + echapper(id) + "\",\"requete\":\"" + echapper(miseAJour) + "\"}";
    }

    /** Lit un corps application/x-www-form-urlencoded (un champ peut se répéter : interet). */
    private static Map<String, List<String>> formulaire(HttpExchange ex) throws IOException {
        String corps = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        Map<String, List<String>> champs = new LinkedHashMap<>();
        for (String paire : corps.split("&")) {
            if (paire.isEmpty()) continue;
            int i = paire.indexOf('=');
            String cle = URLDecoder.decode(i < 0 ? paire : paire.substring(0, i), StandardCharsets.UTF_8);
            String valeur = i < 0 ? "" : URLDecoder.decode(paire.substring(i + 1), StandardCharsets.UTF_8);
            champs.computeIfAbsent(cle, k -> new ArrayList<>()).add(valeur);
        }
        return champs;
    }

    /** Lit une requête SPARQL de src/main/resources/requetes et y place l'étudiant. */
    private static String requete(String nom, String etudiant) throws IOException {
        String texte = new String(ressource("/requetes/" + nom + ".rq"), StandardCharsets.UTF_8);
        return etudiant == null ? texte : texte.replace("%ETUDIANT%", etudiant);
    }

    private static byte[] ressource(String chemin) throws IOException {
        try (InputStream in = ServeurWeb.class.getResourceAsStream(chemin)) {
            if (in == null) throw new IOException("Ressource manquante : " + chemin);
            return in.readAllBytes();
        }
    }

    private static void envoyerJson(HttpExchange ex, int code, String json) throws IOException {
        envoyer(ex, code, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
    }

    private static void envoyer(HttpExchange ex, int code, String type, byte[] corps) throws IOException {
        ex.getResponseHeaders().set("Content-Type", type);
        ex.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        ex.sendResponseHeaders(code, corps.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(corps);
        }
    }

    private static String erreur(String message) {
        return "{\"erreur\":\"" + echapper(message == null ? "erreur inconnue" : message) + "\"}";
    }

    private static String echapper(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                default -> {
                    if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
                    else b.append(c);
                }
            }
        }
        return b.toString();
    }
}
