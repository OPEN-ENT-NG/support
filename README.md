# À propos de l'application Support

* Licence : [AGPL v3](http://www.gnu.org/licenses/agpl.txt) - Copyright Région Hauts-de-France (ex Picardie), Département de l'Essonne, Région Nouvelle Aquitaine (ex Poitou-Charentes), Edifice
* Développeur(s) : ATOS, Edifice, CGI
* Financeur(s) : Région Hauts-de-France (ex Picardie), Département de l'Essonne, Région Nouvelle Aquitaine (ex Poitou-Charentes), Edifice
* Description : Application de gestion de tickets support internes à l'ENT avec gestion de l'escalade vers un service tiers comme Redmine ou Zendesk. L'application permet à un utilisateur d'ouvrir et de suivre un ticket de support sur l'ENT. Un gestionnaire peut prendre en charge le ticket de support, le traiter ou l'escalader au support de niveau 2/3 directement dans l'ENT. Le ticket est alors transféré vers un service tiers automatiquement.

## Build

Depuis la racine, `./build.sh` (sans argument) enchaîne le build du front (`frontend/`), la copie dans le backend (`copyFrontFiles.sh`) et le build Maven du backend (`backend/`), sans Docker : Node/pnpm et Maven doivent être installés localement.

Avec Docker, comme la CI (`Jenkinsfile`) :
<pre>
		cd frontend && ./build.sh clean init build && cd ..
		./copyFrontFiles.sh
		cd backend && ./build.sh init clean build
</pre>

# Présentation du module

## Fonctionnalités

Aide & Support permet de signaler une difficulté ou un problème d'utilisation de l'ENT aux administrateurs de l'établissement.

Il met en œuvre un comportement de recherche sur le sujet et la description des demandes.

## Configuration
Contenu du fichier `backend/deployment/support/conf.json.template` (clé API remplacée par un exemple) :

    {
      "name": "net.atos~support~${supportVersion}",
      "config": {
        "main" : "net.atos.entng.support.Support",
        "port" : 8027,
        "sql" : true,
        "mongodb" : true,
        "neo4j" : true,
        "app-name" : "Aide et support",
        "app-address" : "/support",
        "app-displayName": "support",
        "app-icon" : "support-large",
        "app-type" : "END_USER",
        "host": "${host}",
        "ssl" : $ssl,
        "auto-redeploy": false,
        "userbook-host": "${host}",
        "integration-mode" : "HTTP",
        "mode" : "${mode}",
        "nbTicketsPerPage" : 25,
        "external-service-name" : "$PivotExternalServiceName",
        "activate-escalation" : $activateEscalation,
        "bug-tracker-name" : "$SupportBugTrackername",
        "bug-tracker-host" : "support.web-education.net",
        "bug-tracker-port" : 80,
        "bug-tracker-api-key" : "<clé API Redmine>",
        "bug-tracker-projectid" : 39,
        "bug-tracker-resolved-statusid" : 3,
        "bug-tracker-closed-statusid" : 5,
        "escalation-httpclient-maxpoolsize" : 16,
        "escalation-httpclient-keepalive" : false,
        "escalation-httpclient-tryusecompression" : true,
        "threshold-direct-export-tickets": "$supportThresholdDirectExportTickets",
        <% if (SupportBugTrackername != null && "PIVOT".equals(SupportBugTrackername)) { %>
         "user-iws-id" : "$SupportUserIwsId",
         "user-iws-name" : "$SupportUserIwsName",
         "status_iws":{
               "STATUS_NEW":"Ouvert",
               "STATUS_OPENED":"En cours",
               "STATUS_WAITING":"En attente de réponse utilisateur",
               "STATUS_RESOLVED":"Résolu",
               "STATUS_CLOSED":"Fermé"
          },

		<% } %>
        "refresh-period" : 15,
      <% if (swiftUri != null && !swiftUri.trim().isEmpty()) { %>
          "swift" : {
              "uri" : "${swiftUri}",
              "container" : "${swiftContainer}",
              "user" : "${swiftUser}",
              "key" : "${swiftKey}"
          }
      <% } else { %>
            "gridfs-address" : "wse.gridfs.persistor"
      <% } %>
      }
    }

Les paramètres spécifiques à l'application support sont les suivants :

        "activate-escalation" : booléen permettant d'activer / de désactiver l'escalade vers un outil de ticketing externe
        
        Si l'escalade est activée, les paramètres suivants sont nécessaires.
                
        "bug-tracker-name" : "Nom de l'outil de ticketing externelié au module. Les valeurs possibles sont REDMINE, PIVOT ou ZENDESK"
        
Autres paramètres :

        "nbTicketsPerPage" : nombre de tickets par page dans les listes (25 par défaut)
        "threshold-direct-export-tickets" : seuil d'export direct des tickets, transmis au front par la route de configuration (ConfigController)

Selon le bugtracker paramètré ci dessus, les paramètres suivants sont nécessaires         

REDMINE : 

        "bug-tracker-host" : hostname du serveur hébergeant Redmine
        "bug-tracker-port" : port du serveur hébergeant Redmine
        "bug-tracker-api-key" : clé associée au compte Redmine utilisé pour l'escalade. Elle permet de faire des appels REST. Cf http://www.redmine.org/projects/redmine/wiki/Rest_api#Authentication
        "bug-tracker-projectid" : identifiant du projet Redmine
        "bug-tracker-resolved-statusid" : entier correspondant au statut "Résolu" dans Redmine
        "bug-tracker-closed-statusid" : entier correspondant au statut "Fermé" dans Redmine
        "refresh-period" : période de rafraîchissement en minutes. L'ENT récupère les données de Redmine et les sauvegarde toutes les "refresh-period" minutes

        "escalation-httpclient-maxpoolsize" : paramètre "maxpoolsize" du client HTTP vert.x utilisé par le module Support pour communiquer avec Redmine en REST
        "escalation-httpclient-keepalive" : paramètre "keepalive" du client HTTP vert.x utilisé par le module Support pour communiquer avec Redmine en REST
        "escalation-httpclient-tryusecompression" : paramètre "tryusecompression" du client HTTP Vert.x utilisé par le module Support pour communiquer avec Redmine en REST

        Se reporter à la documentation des options du client HTTP Vert.x 4 (HttpClientOptions) pour le détail de ces paramètres : https://vertx.io/docs/apidocs/io/vertx/core/http/HttpClientOptions.html

PIVOT : outil de ticketing IWS (ISILOG)

        "user-iws-id" : "0 ou identifiant d'un compte dans l'annuaire apparaissant sur les commentaires sur les tickets provnant de IWS",
		"user-iws-name" : "Nom de l'utilisateur affiché pour les commentaires sur les tickets en provenance de IWS",
        "external-service-name" : nom du service externe transmis à SupportPivot ("iws" par défaut)
        "status_iws" : correspondance entre les statuts de l'ENT (STATUS_NEW, STATUS_OPENED, STATUS_WAITING, STATUS_RESOLVED, STATUS_CLOSED) et les libellés des statuts IWS

        IWS nécessite d'avoir installer le module NG supplémentaire SupportPivot.

ZENDESK :

        "zendesk-remote" : connexion à l'API Zendesk (objet lu par org.entcore.common.remote.RemoteClient)
        "zendesk-escalation-conf" : configuration de l'escalade (voir ZendeskEscalationConf.java)
        "zendesk-issue-template" : modèle des tickets créés dans Zendesk (voir ZendeskIssue.java)
        "zendesk-refresh-period" : période de rafraîchissement en minutes (par défaut "refresh-period", sinon 30)

        Ces clés ne figurent pas dans le template de déploiement : elles sont à ajouter à la configuration du module.
