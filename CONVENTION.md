---
name: invoice-manager
description: Manuel d'exploitation complet du projet Invoice Manager (Spring Boot 4 / Thymeleaf / Hibernate 7 / SQL Server, package sa.datamine.invoice). Méthode de travail avec l'utilisateur, protocole de changement, conventions de code, de nommage, de base de données (contraintes base -> métier -> affichage), de messages et d'erreurs, d'UX/UI, de dataviz, de vérification, de documentation, pièges connus, décisions anciennes et propositions. À charger avant TOUTE modification de ce dépôt (Java, templates Thymeleaf, app.css/app.js, scripts SQL, import, dashboard, documents) et avant tout rapport de fin de tâche.
---

# Invoice Manager – Conventions du projet

Rédigé le 11/11/2026 à partir de tout l'historique de la discussion (28/10 → 11/11/2026, plusieurs sessions) et de
l'état réel du dépôt. Il contient ce qui est **propre à ce projet** (vocabulaire, écrans, règles métier, scripts) ; les
bonnes pratiques valables pour **tous** les projets sont dans le `SKILL.md` général. Il remplace la mémoire de la
conversation : **le lire avant d'agir**.

Légende des étiquettes :

- **[Règle]** : demandée explicitement par l'utilisateur (à ne jamais enfreindre sans son accord).
- **[Pratique]** : choix établi pendant le projet, appliqué partout (à respecter, à faire évoluer seulement en le disant).
- **[À valider]** : proposition de l'assistant, **pas encore décidée** (chapitre 18 surtout).

Fichiers voisins, à ne pas confondre :

| Fichier | Langue | Lecteur | Rôle |
|---|---|---|---|
| `SCENARIO.md` | FR | l'utilisateur et l'assistant | logique métier actuelle, devises non appliquées, questions du sprint taux de change |
| `DOCUMENTATION.docx` | EN | les utilisateurs finance | guide d'utilisation point par point, avec emplacements de captures |
| `CONVENTION.md` (ce fichier) | FR | l'assistant et l'équipe | conventions **de ce projet** : méthode avec l'utilisateur, règles de code, de base, de messages, d'UX, pièges |
| `SKILL.md` | FR | l'assistant | bonnes pratiques de développement **générales**, réutilisables sur tous les projets |

---

## 0. À lire en premier : les 32 règles d'or

1. **[Règle]** Répondre en **français**. Interface, messages, commentaires de code, noms : en **anglais**.
2. **[Règle]** **Ne jamais toucher la base de l'utilisateur** : ni écriture, ni exécution de script. On livre des scripts
   idempotents (`migrations/` + `staging/`) et l'utilisateur les lance. Lecture seule uniquement s'il le demande.
3. **[Règle]** **Poser les questions avant de coder** quand c'est flou ou risqué (« as-tu des questions ? », « pose des
   questions si tu en as besoin »). Option recommandée en premier. Ne pas demander ce qui se lit dans le code. Après la
   réponse, ne pas re-discuter.
4. **[Règle]** Faire **exactement** ce qui est demandé (« fais seulement ça »), **peu de fichiers**, changements
   concis. Signaler ce qu'on remarque en plus, sans le faire d'office.
5. **[Règle]** « **Tout est toujours recalculé** » : un statut n'est jamais saisi, il se calcule à chaque changement.
6. **[Pratique]** Le **service est la source de vérité** : toute règle visible à l'écran (bouton caché, champ requis)
   est **recontrôlée côté service**. Cacher un bouton n'est jamais une protection.
7. **[Règle]** Une contrainte de la base se propage **base → entité → service → formulaire → affichage → import →
   données de test → documents** (chapitre 5.6). Pas de contrainte seulement à l'écran.
8. **[Règle]** **NULL est vraiment NULL** : jamais `0` ni `""` pour une valeur absente.
9. **[Règle]** **Aucun code inutile** : appels, affectations, `set`, constructeurs, données envoyées à la vue et jamais
   lues, imports, méthodes, champs, classes CSS (chapitre 11).
10. **[Règle]** **CSS uniquement dans `app.css`**, **JS uniquement dans `app.js`** (sauf logique propre à une page :
    audit). Aucun `<style>`, aucune couleur dans un template.
11. **[Règle]** Messages : « **quoi : raison. que faire.** », par `Flash` et les exceptions typées. Jamais `window.alert`
    ni `window.confirm`, jamais de texte technique, **plus de page 500 pour une erreur prévisible**.
12. **[Règle]** Statuts en **MAJUSCULES**, avec **couleur + icône + libellé** (jamais la couleur seule).
13. **[Règle]** Tout lien vers une liste dit « **Open …** » : jamais de variante.
14. **[Règle]** **Symétrie et alignement** partout (« TOUT DOIT ÊTRE ALIGNÉ ET SYMÉTRIQUE ») ; épurer le CSS.
15. **[Règle]** Filtres : **une ligne**, requêtes **en base** (pas de recherche JS sur Entrée), boutons **Filter /
    Reset**, **chips** de filtres actifs, **pagination côté serveur**.
16. **[Règle]** Formats : montants `1,234.56`, compteurs `1,234`, dates `yyyy-MM-dd` **sans l'heure** (affichages et
    formulaires).
17. **[Règle]** Compiler et tester **dans une copie du scratchpad**, **jamais Maven dans le dossier du projet** (l'app
    tourne avec devtools).
18. **[Pratique]** **Vérifier avant d'annoncer « fait »** ; dire **explicitement ce qui n'a pas pu être vérifié**
    (JavaScript, SQL réel, navigateur).
19. **[Règle]** **Commit et push uniquement sur demande.** L'utilisateur commit lui-même, souvent en cours de session.
20. **[Pratique]** Mettre à jour **dans le même changement** : `table.sql` + migration, `SCENARIO.md`,
    `DOCUMENTATION.docx`, et ce fichier si une convention change.
21. **[Pratique]** Fins de ligne **CRLF**, **≤ 120 colonnes**, imports triés (les fichiers du projet sont en CRLF).
22. **[Règle]** On est en **phase de développement** : pas de données existantes à préserver sauf demande. Mais les
    scripts livrés restent idempotents et signalent les conflits.
23. **[Pratique]** L'utilisateur **édite et reformate lui-même** les fichiers : relire avant d'éditer, retoucher le
    minimum, ne jamais écraser ses changements.
24. **[Pratique]** **La dernière instruction gagne.** Les décisions se renversent (chapitre 2) : mettre à jour les
    documents plutôt que garder l'ancienne règle.
25. **[Règle]** **Ne pas sur-généraliser** : un fragment Thymeleaf seulement pour un bloc répété qui doit rester
    identique (messages, résumé de filtres, pagination, tuiles de matching). Sinon répéter le code, mais **de façon
    cohérente** partout.
26. **[Pratique]** **Vocabulaire fixe** (chapitre 10.3) : Payment, GP invoice, CID, Invoice amount, Amount
    received, Unallocated…
27. **[Règle]** Un blocage d'outil ou de permission : **ne pas contourner**, expliquer et laisser l'utilisateur décider.
28. **[Règle]** Dataviz : **forme d'abord, couleur ensuite**, une table jumelle pour chaque graphique, un clic ouvre la
    liste déjà filtrée (chapitre 9.9).
29. **[Règle]** **Avertir plutôt que muter** : jamais de mise à jour en cascade ni de modification d'une clé étrangère
    sensible « en douce ». On prévient l'utilisateur de ce qui va se passer.
30. **[Pratique]** « **As-tu compris ?** » : reformuler la règle en quelques lignes avec ses conséquences **avant** de
    coder. « Comprends-tu la gravité ? » : donner les options, les risques et une recommandation.
31. **[Pratique]** Un livrable (document, message, script) est écrit **pour son lecteur** ; la première ligne du
    message de remise nomme l'audience (« Écrit pour : … »).
32. **[Pratique]** Quand l'utilisateur dit « ça reste moche », **itérer sur le visuel** sans défendre l'existant :
    proposer, montrer la structure, ajuster.

---

## 1. Le projet en une page

### 1.1 Objet
Les **paiements bancaires** reçus par la finance (relevés HSBC en USD, relevés standards en ZAR, ou saisie manuelle)
doivent être **rapprochés** (matching) des **GP invoices**, les factures du système interne. L'application suit ce
rapprochement paiement par paiement. L'application **ne sert qu'à lier GP et paiements** : les GP existent déjà dans
le système interne.

### 1.2 Pile technique
Spring Boot **4.1.2**, Java **21**, Spring MVC + **Thymeleaf 3.1** (+ `thymeleaf-extras-springsecurity6`),
**Spring Security 7** (+ OAuth2 Client : connexion Microsoft Entra ID), Spring Data JPA / **Hibernate 7**
(`ddl-auto=validate` : l'entité doit coller à la base),
**SQL Server** (`mssql-jdbc`, port **1433**, base `db_invoice`, compte applicatif `invoice_app`), Lombok, Spring
Validation (utilisée seulement par `UserFormDto`), Apache POI **5.4.1** (import Excel), devtools, packaging **JAR**
(Tomcat embarqué, image Docker sur Azure App Service : `DEPLOYMENT_GUIDE.md`). Front : Bootstrap **5.3.3 CSS seulement** (son JS n'est **pas** chargé) + Bootstrap Icons 1.11.3
+ police Inter + Chart.js **4.4.7** (dashboard) par CDN, **app.css** et **app.js** maison.

### 1.3 Dossiers
- Racine git : `…\Finance_Invoice_20261027\invoice` (README.md vide, `CONVENTION.md`, `SCENARIO.md`,
  `DOCUMENTATION.docx`, `SKILL.md`, deux relevés Excel d'exemple, dossier `invoice/`).
- Projet Maven : `…\invoice\invoice` (`pom.xml`, `src/`, `database/`, `docs/`, `uploads/` ignoré par git).
- Le chemin contient des **espaces** (OneDrive) : toujours entre guillemets.
- Packages `sa.datamine.invoice.` : `config`, `controller`, `dto`, `entity`, `exception`, `repository`, `security`,
  `service`.
- Ressources : `templates/{audit,auth,client,currency,dashboard,error,fragments,gp-invoice,payment,user}`,
  `static/{css/app.css,js/app.js,images}`. `application.properties` est **ignoré par git**
  (secrets) : ne jamais l'afficher ni le modifier sans demande.

### 1.4 Modules et URLs
| Menu | URL | Accès |
|---|---|---|
| Dashboard | `/dashboard` (`/` redirige) | authentifié |
| Payments | `/payments` (+ `/new`, `/edit/{id}`, `/view/{id}`, `/save`, `/delete/{id}`, `/import`, `/link/preview`, `/link`, `/view/{id}/unlink`, `/view/{id}/unlink-all`, `/view/{id}/details…`) | authentifié |
| Clients | `/clients` | authentifié |
| GP invoices | `/gp-invoices` (`/validate/{id}` admin seulement, `/quick` JSON pour la popup) | authentifié |
| Currencies | `/currencies` | authentifié |
| Users | `/users` | **ADMINISTRATOR** |
| Audit logs | `/audit-logs`, `/api/audit-logs` | **ADMINISTRATOR** |
| Connexion | `/login`, `/oauth2/authorization/entra`, `/login/oauth2/code/entra`, `/logout` | selon le cas |

Rôles : `ADMINISTRATOR`, `MEMBER`. Statuts utilisateur : `ACTIVE`, `INACTIVE` (seuls les actifs se connectent ; on ne
supprime **jamais** un utilisateur, on change son statut).

### 1.5 Scripts de base de données
`database/migrations/NNN-migration_<description>.sql` (000 à 023 à ce jour) pour **faire évoluer une base existante** ;
`database/staging/` pour **(re)créer** : `init.sql` (base, login, utilisateur, droits), `table.sql` (tout le schéma),
`data.sql` (référentiels : statuts, rôles, pays, USD/ZAR, utilisateurs), `fictif.sql` (données de test sur 24 mois,
avec purge commentée), `reset.sql` (vide les paiements et leurs dépendances). **Les deux dossiers évoluent ensemble.**

### 1.6 Branches et dépôt
Branche de travail actuelle : `dev` (les fonctionnalités passent par des branches `feature-…` fusionnées par pull
request dans `dev`). `main`, `spreadsheet` (ancien nom du module), `features/import` (import fusionné le 10/11).
`core.autocrlf=true` et `.gitattributes` : `* text=auto`.

---

## 2. Chronologie : ce qui s'est passé et ce qui s'est renversé

### 2.1 Phases
- **28/10 – fondations (module « spreadsheet »)** : `header.html` (head, CSS, JS) appelé **une fois** et `navbar.html`
  séparé ; matching initial (montant reçu comparé aux GP), détails et historique ; **« TOUT EST TOUJOURS RECALCULÉ »** ;
  pas de CSS dans les pages ; pagination **côté métier** ; filtres Clients / Countries / Status sur une ligne, dates
  sous Clients et Countries, boutons sous Status (« il ne devrait y avoir que deux div à niveau horizontal ») ;
  recherche client dans les formulaires ; suppression par confirmation ; GP links limités à 5 et paginés ; statut
  « style data visualisation » ; description tronquée avec aperçu au survol.
- **29/10 – socle** : `table.sql` complet (pays du monde, ZAR, utilisateurs, clients fictifs), script de création base/login ;
  dashboard ; **nouvelle règle** : un total de GP qui dépasse le montant → **NOT RESOLVED**, seules options modifier
  ou supprimer une GP, plus d'ajout ; une GP identique → **impossible**, avec message et lien vers le paiement qui
  l'utilise ; `init.sql` / `reset.sql` ; **rôles** (007), gestion des utilisateurs réservée aux admins (remplace
  « Register »), **statut utilisateur** + historique ; pages d'erreur ; base renommée `db_invoice` ; `migrations/` et
  `staging/` mis à jour ensemble.
- **02/11** : plus de suppression d'utilisateur ; redirection de login vers une **image** corrigée (`/images/**` en
  `permitAll`) ; harmonisation des textes ; message « Unavailable account » pour un compte inactif ; **fusion du
  système d'audit d'un collègue sans le casser** ; page d'audit retravaillée ; **revue de code** ciblée.
- **09/11** : renommages (spreadsheet → payment, « GP invoice » et non « GP ID », description après account number…),
  d'abord à l'affichage puis **jusqu'au métier et à la base** (« Tout, URLs comprises ») ; recherches client / user
  **en base** avec Filter / Reset ; sémantique **Client / Account number** ; **taux de change construit puis abandonné**
  (chapitre 17) ; fusion de `features/import` **en gardant notre nommage** ; USD ni modifiable ni supprimable ; devise
  reçue limitée à USD / ZAR.
- **10/11** : import (page, **aperçu du CSV et non du résultat**, deux boutons Import, journal d'audit) ; **sprint GP
  invoice** (tables, statuts, historique, CRUD, validation par l'admin) ; catégorie ajoutée puis **retirée** ; ordre des
  colonnes de la liste ; WHT et invoice amount **nullables** ; devise d'invoice libre ; ligne cliquable avec survol ;
  détails d'audit avec « + ».
- **11/11** : `received_amount` et sa devise **NOT NULL** ; `date_payment` ; statuts en capitales et en couleur ;
  `PENDING GP VALIDATION` ; **paiements liés** (`id_link`, séquence) ; dashboard refondu ; revue des
  requêtes ; **matching sur l'invoice amount** ; camembert ; séparateurs de milliers ; dates sans heure ; tri par
  colonne ; **standardisation des messages** (chapitre 8) ; `SCENARIO.md`, `DOCUMENTATION.docx`, `fictif.sql` ;
  description NOT NULL ; huit KPI ; pastilles de filtre ; barre de recherche à suggestions pour la GP.
- **18/11** : `account_number` devient **CID** partout (colonne, champ, URL, libellés : migration `022`) ; **clients
  liés** (`client.id_link`, séquence propre, liste des clients en blocs teintés, « Unlink » dans Edit client) ;
  filtre des paiements par client étendu aux clients liés ; paiements de clients liés acceptés ; **aucune mise à jour
  de clé étrangère** (« pas de update de FK cette fois-ci »).

### 2.2 Renversements à connaître (la dernière décision gagne)
| Sujet | Avant | Maintenant |
|---|---|---|
| Comparaison du matching | montant **reçu** vs GP | montant **facturé (invoice amount)** vs GP ; sans invoice amount → NOT MATCHED, matching bloqué |
| Ajout de GP trop grand | autorisé | NOT RESOLVED ; ajout interdit, modifier / supprimer seulement |
| Liste des paiements | account number affiché (09/11) | **nom du client** affiché (10/11) |
| Catégorie de GP invoice | ajoutée (10/11) | **retirée** le même jour |
| Taux de change | construit (09/11) | **abandonné** (« sans retour »), à refaire plus tard |
| Statuts | pas de couleur (« annule ça », 11/11) | couleur **par sens**, avec icône |
| Donut (skill dataviz) | à éviter | **camembert** demandé pour Matching status |
| Heure | affichée | **jamais affichée** (affichages et formulaires) |
| Suppression d'utilisateur | prévue | **supprimée** : statut seulement |
| Invoice currency | USD seulement | **toute devise** |
| Montant minimum / maximum en filtre | présent | retiré (« l'affichage est plus beau et aligné ») |
| Client d'un groupe de paiements | un seul client, propagé aux paiements liés à l'édition (11/11) | un client **ou des clients liés entre eux** ; l'édition d'un paiement **ne change jamais** le client des autres (18/11) |
| `GP ID` comme libellé de colonne | `GP ID` | « GP invoice » dans les libellés, **GP ID** gardé pour l'identifiant saisi (colonne `reference`) |

---

## 3. Méthode de travail avec l'utilisateur

### 3.1 Qui est l'utilisateur
Développeur de l'équipe Datamine, qui fait évoluer l'application **par sprints** (« on procède par sprint »). Messages
courts, rapides, en français avec des fautes de frappe : les lire pour l'intention, jamais pour la lettre. Il contrôle
**visuellement** chaque résultat, remarque le moindre écart d'alignement, de vocabulaire ou de comportement, et le dit
(souvent en majuscules : « ÉPURE », « VÉRIFIE… », « PAS DE CODE EN TROP »). Il **répète** une remarque quand elle n'a
pas été généralisée (« j'ai déjà fait cette remarque de texte généralisé ») : **appliquer une remarque partout dès la
première fois**.

### 3.2 Réflexes de conversation
- **Avant d'implémenter** un changement non trivial : questions (outil `AskUserQuestion`, 1 à 4 questions, options
  distinctes, la recommandée en premier). Il répond souvent par « Other » avec une précision : lire la réponse en
  entier, elle remplace l'option.
- Il dit **« go »** pour lancer après les questions. Sans « go » après « pose les questions », ne pas coder.
- **« Fais seulement ça »** / **« juste le doc »** / **« change juste les tables »** : s'en tenir strictement au périmètre
  (ex. sprint GP : ne pas toucher au matching ni à l'affichage tant qu'il ne l'a pas demandé).
- **« As-tu compris ? »** : reformuler (règle, conséquences, cas limites) et attendre.
- **« Comprends-tu la gravité de ce que je dis ? conseille sur le meilleur modèle »** : exposer les options, les
  risques, recommander.
- **« Fais un regard de régression »** / **« juge l'accuracy et l'exactitude »** : audit honnête de ce qui a été fait,
  **y compris les erreurs de l'assistant**, avec corrections.
- **Messages interrompus** (« [Request interrupted by user] ») : il renvoie ensuite la bonne version ; ne traiter que
  la dernière, ne pas relancer d'actions lourdes.
- **Fichiers ouverts / lignes sélectionnées dans l'IDE** : indices sur le sujet (ex. il sélectionne `country_id` puis
  parle d'account number unique). Contexte seulement, jamais une demande en soi.
- Il **teste l'application** et rapporte des symptômes (« new user ne fonctionne pas ? », « je ne vois pas le
  message ») : diagnostiquer avant de corriger ; chercher d'abord une cause d'environnement (ressource non copiée par
  l'IDE, session devtools, port) avant de toucher au code.
- Il peut **annuler en bloc** une fonctionnalité (taux de change) en changeant de branche : repartir de l'état du code
  qu'il indique, ne pas ressusciter l'ancien code.

### 3.3 Ce qu'il attend d'un rapport de fin
Court, en français, sans emoji, **sans récapituler la conversation**. Dans l'ordre : ce qui a changé (par thème), les
**vérifications faites** (chiffres), ce qui **n'a pas pu être vérifié**, ce qu'**il** doit faire (migrations à lancer,
redémarrer, ouvrir dans Word), les **décisions prises par défaut**, et une **question** si une décision lui revient.
Ne jamais dire « fait » pour une chose non vérifiée. Citer les fichiers en liens relatifs cliquables. Détail au chapitre
19.

### 3.4 Communication pendant le travail
Phrases d'avancement très courtes (« Je lis X, puis j'écris Y »). Pas de long préambule, pas d'auto-félicitation.
Quand un outil est lent, dire ce qu'on fait. Quand une action est refusée par une permission, **s'arrêter et expliquer**.

---

## 4. Protocole de changement

### 4.1 Les étapes
1. **Comprendre** : relire le message, les fichiers concernés, `git status` (l'utilisateur a pu commiter ou éditer).
2. **Chercher tous les usages** (`grep`) dans **toutes** les couches avant de modifier : base, entité, repository,
   service, contrôleur, template, JS, CSS, harnais, documents.
3. **Questions** si ambigu (3.2). Reformuler si « as-tu compris ? ».
4. **Écrire les changements** par **scripts Python à remplacements exacts** (chapitre 4.2).
5. **Compiler** dans la copie scratchpad ; **lancer les vérifications** adaptées (chapitre 12).
6. **Mettre à jour les documents** (chapitre 13).
7. **Rapport** (chapitre 19). Rien n'est commité.

### 4.2 Écrire les modifications
- Préférer un **script Python** par changement (fichier dans le scratchpad) qui : lit en `newline=''`, détecte CRLF,
  normalise en LF pour remplacer, exige **exactement 1 occurrence** de chaque texte ancre (sinon échec explicite),
  réécrit en CRLF. Les heredocs Bash cassent sur les **apostrophes**, les **antislashs** et les `\u` : écrire alors le
  script avec l'outil `Write`.
- Pour une petite retouche d'un seul fichier : l'outil `Edit`. Après une série d'éditions : **contrôler les fins de
  ligne** (`file …`) et rétablir le CRLF (`perl -0pi -e 's/\r?\n/\r\n/g'`).
- **Essai à blanc** sur une copie pour les gros scripts (migrations de messages, renommages), compiler la copie, puis
  appliquer au projet.
- Après chaque script : compter les occurrences remplacées, chercher les **restes** (`grep` de l'ancien texte).
- Les fichiers Java **ASCII** : les caractères non ASCII s'écrivent en échappements (`…`, `﻿`) ; l'outil
  `Write` transforme parfois ces échappements en vrais caractères invisibles : vérifier avec `grep -P '[^\x00-\x7F]'`.
- **120 colonnes** : couper les lignes de messages longues ; trier les imports du projet ; supprimer les imports
  devenus inutiles.

### 4.3 Checklists par type de changement
**A. Nouvelle colonne ou nouvelle contrainte en base** → chapitre 5.6 (cascade complète).

**B. Nouvelle règle métier**
- [ ] Reformulée et confirmée (« as-tu compris ? »).
- [ ] Écrite dans le **service** (jamais seulement dans le contrôleur ou le template).
- [ ] Exception **typée** avec message « quoi : raison. que faire. ».
- [ ] Statut recalculé et historique écrit si le résultat change (`recordHistory`).
- [ ] Audit écrit (succès **et** refus si pertinent).
- [ ] Écran : bouton / champ caché ou désactivé **et** message explicite si l'action est tentée quand même.
- [ ] Test de règle (faux repositories) + rendu des pages.
- [ ] `SCENARIO.md`, `DOCUMENTATION.docx`, ce fichier si besoin.

**C. Nouvel écran ou nouvelle liste**
- [ ] Gabarit existant copié (chapitre 9.3) : en-tête, fil d'Ariane, carte, barre d'outils, filtres, chips, tableau,
      pied de page / pagination.
- [ ] Filtres en base + `listUrl` + chips ; pagination serveur ; tri par colonne (`data-sortable`).
- [ ] Libellés de la table des vocabulaires (10.3) ; liens « Open … » ; statuts en capitales avec `data-status`.
- [ ] Messages par `fragments/messages :: flash`.
- [ ] Ajouté au menu (`navbar.html`) avec le bon contrôle de rôle ; règle de sécurité dans `SecurityConfig`.
- [ ] Rendu dans le harnais (`RenderAll`) : nouveau scénario ; vérification du CSS inutilisé.

**D. Nouveau message ou nouvelle exception** → chapitre 8 ; ajouter le cas au chapitre « Messages reference » de
`DOCUMENTATION.docx`.

**E. Renommage** (voir 10.5) : demander la **liste exacte** des noms, puis confirmer le périmètre (« affichage
seulement » ou « jusqu'au métier et à la base »), si une migration est voulue ou seulement `table.sql`, et ce qu'on
garde (ex. `gp_id`).

**F. KPI ou graphique du dashboard** → chapitre 9.9 ; requête d'agrégat en base ; lien « Open … » ; table jumelle ;
info-bulle `ⓘ` si la définition n'est pas évidente.

**G. Changement JavaScript** → chapitre 9.8 ; équilibrage des accolades (pas de node) ; **liste de test manuel** donnée
à l'utilisateur (chapitre 12.5), car le JS n'est pas exécutable ici.

**H. Changement de document** → chapitre 13.

---

## 5. Base de données

### 5.1 Nommage
| Élément | Convention | Exemples |
|---|---|---|
| Table | `snake_case`, **singulier** | `payment`, `payment_details`, `gp_invoice`, `app_user` |
| Clé primaire | `id_<table>` `INT IDENTITY(1,1)` | `id_payment`, `id_gp_invoice` |
| Clé étrangère (colonne) | `<référence>_id` | `client_id`, `payment_id`, `received_currency_id` |
| Référentiel | `<x>_status` avec `code` (clé métier, **MAJUSCULES**) et `value` (libellé) | `payment_status`, `user_status`, `gp_invoice_status`, `role` (+ `level`) |
| Historique | `<x>_history` | `payment_history`, `gp_invoice_status_history`, `user_history` |
| Date d'ajout | `date_add DATETIME2(0)` défaut `SYSDATETIME()` | |
| Dates métier | `date_payment`, `date_invoice` (`DATE`) | |
| Montants | `<x>_amount DECIMAL(18,2)` | `received_amount`, `invoice_amount`, `wht_amount` |
| Textes | `NVARCHAR(n)` ; `NVARCHAR(MAX)` pour les notes | |
| Séquence | `seq_<nom>` | `seq_id_link` |
| Contraintes | `PK_`, `FK_`, `UQ_` (contrainte UNIQUE), `CK_`, `DF_`, `IX_` + table (+ colonne) | `CK_payment_invoice_pair`, `FK_payment_details_gp_invoice` |
| Index unique | `UX_` + table + colonne | `UX_payment_details_gp_invoice_id` |
| Index filtré | index avec `WHERE col IS NOT NULL` pour une colonne nullable | `IX_payment_id_link` |

Écart connu : l'index `UQ_client_cid` (migrations 020 et 022) est un **index unique filtré** nommé avec le préfixe
`UQ_` alors que la convention donne `UX_` aux index uniques. Ne pas le renommer sans migration (voir chapitre 18).

### 5.2 Types et valeurs
- Montants jamais en `FLOAT` ; en Java `BigDecimal`, échelle 2, **16 chiffres + 2 décimales** maximum (contrôlé par
  `PaymentService.checkDigits`).
- Dates : `LocalDateTime` pour `date_payment` (colonne `DATETIME2(0)`), `LocalDate` pour `date_invoice`. Le champ
  de formulaire est une **date sans heure** ; un paiement existant garde son heure si le jour ne change pas.
- Textes : une longueur maximale par colonne, contrôlée aussi côté service (`checkLength`) et dans le formulaire
  (`maxlength`).
- Codes de statut : texte avec espaces en **MAJUSCULES** (`NOT MATCHED`, `PENDING GP VALIDATION`) ; ce sont des clés
  métier, **ne jamais les traduire ni les modifier**.

### 5.3 Contraintes utilisées
Paire invoice amount / devise (`CK_payment_invoice_pair`), montants `>= 0`, `received_amount` et sa devise `NOT NULL`,
`description` `NOT NULL` (021), `client_id` nullable (paiement importé), CID **unique s'il est renseigné**
(index filtré, 020 et 022), une GP invoice appartient à **un seul** paiement (`UX_payment_details_gp_invoice_id`), codes de
statut uniques, `reference` de GP unique **sans tenir compte de la casse** (contrôlé côté service aussi).

### 5.4 Scripts de migration (`database/migrations`)
- Nom : `NNN-migration_<description_snake_case>.sql` ; numéro **suivant** le dernier (jamais de doublon : une collision
  a déjà eu lieu avec « 007 »).
- En-tête : bloc de commentaire (`-- ====`) qui dit **ce que fait** le script, ses **prérequis**, « Safe to run more
  than once ». Puis `USE [db_invoice]; GO`, `SET NOCOUNT ON; GO`.
- **Idempotent** : `IF OBJECT_ID(N'dbo.x', N'U') IS NULL`, `IF COL_LENGTH('dbo.t','c') IS NULL`,
  `IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = … AND object_id = OBJECT_ID(…))`.
- **Données en conflit** (passage à `NOT NULL`, à `UNIQUE`) : le script **liste les lignes fautives** (`SELECT`) puis
  `THROW 50<NNN>, N'…', 1;` sans rien modifier. Il n'invente jamais de valeurs. Codes `THROW` : `50` + numéro de
  migration (50020, 50021) ; `501xx` pour `fictif.sql`.
- Un `ALTER COLUMN` **ou un renommage de colonne** (`sp_rename`) est **bloqué par un index dépendant** (erreurs 5074 et
  4922), notamment un **index filtré** dont le `WHERE` cite la colonne : supprimer l'index, modifier la colonne, puis le
  recréer, dans une transaction avec `SET XACT_ABORT ON`. Un lot `GO` qui échoue **n'arrête pas les suivants** : chaque
  lot teste l'état réel (le script se relance après n'importe quel arrêt). Exemple : migration 022.
- `GO` sépare les lots : les variables `DECLARE` ne passent pas d'un lot à l'autre.
- Une **séquence** demande `GRANT UPDATE ON OBJECT::dbo.seq_… TO invoice_app`. Le compte applicatif ne fait que lire /
  écrire les tables (aucun DDL).
- Le port **1434** est celui de la connexion administrateur dédiée (DAC) : l'application utilise **1433**.
- Chaque migration est **aussi reportée dans `staging/table.sql`** (schéma complet) ; `data.sql` si c'est un
  référentiel.

### 5.5 Données
- `data.sql` : référentiels seulement (statuts, rôles, pays, devises USD / ZAR, utilisateurs de départ). Pas de clients.
- `fictif.sql` : **jeu de test** de 24 mois, 6 à 25 paiements par mois, clients de pays africains, devises ZAR / USD /
  EUR / CAD / AUD, **tous les cas** (sans client, sans invoice amount, PENDING, PARTIAL, COMPLETED, NOT RESOLVED,
  groupes liés, GP en autre devise, WHT, GP libres). Il est **généré** par un script à graine fixe ; marqueurs de
  purge : GP `GPF-…`, comptes `CID-F…`, première note d'historique « Created (fictitious data) » ou « Imported from
  FIC-… ». Toute nouvelle contrainte de base doit être respectée par ce jeu de test.
- Les noms de clients de démonstration suivent la sémantique réelle : **Client** = ce que donne la banque (nom,
  société, numéro de compte bancaire) ; **CID** = identifiant interne `CID001`, saisi plus tard.

### 5.6 Cascade d'une contrainte « base → métier → affichage » **[Règle]**
Quand une colonne devient `NOT NULL`, `UNIQUE`, plus courte, ou d'un autre type, **tout** suit dans le même changement :

| Couche | À faire | Exemple (description `NOT NULL`) |
|---|---|---|
| Migration | script idempotent qui liste les conflits et s'arrête | `021-migration_payment_description_required.sql` |
| `table.sql` | schéma à jour | `description NVARCHAR(500) NOT NULL` |
| Entité | `nullable = false`, `length`, `unique` | `@Column(name = "description", nullable = false, length = 500)` |
| Service | contrôle + message | « Description is required. » |
| Formulaire | `required` / `maxlength` / `min` / `step` ; repère `*` rouge ou libellé « Optional » | champ marqué `*` |
| Affichage | « None » / « Not provided » **seulement** pour ce qui est nullable | |
| Import | une ligne qui viole la contrainte **arrête** l'import avec sa position | « CSV row 5 has no narrative » |
| Données de test | `fictif.sql` et jeux du harnais respectent la contrainte | |
| Harnais | `SchemaCheck` (colonnes ↔ `table.sql`), tests de règle | |
| Documents | `SCENARIO.md`, `DOCUMENTATION.docx` (champ requis, messages) | |

Le sens inverse compte aussi : un champ rendu **facultatif** (ex. client en édition) l'est à l'écran **et** dans le
service ; il reste obligatoire là où la règle le veut (création).

---

## 6. Couche Java

### 6.1 Rôles des couches
- **Entity** : mapping fidèle de la table (`@Table`, `@Column(name = …)`), Lombok `@Getter @Setter`, quelques getters
  dérivés (`PaymentDetails.getGpId()`), `@CreationTimestamp` pour `date_add`. Pas de logique métier.
- **Repository** : requêtes uniquement. Voir 6.2.
- **Service** : **toute** la logique et tous les contrôles. `@Transactional` au niveau classe, `readOnly = true` sur les
  lectures. Les services lèvent des **exceptions typées** (6.5).
- **Controller** : fin. Lit les paramètres, appelle un service, remplit le modèle, choisit la vue ou la redirection,
  écrit l'**audit**, appelle `Flash`. Aucune règle métier.
- **DTO** : `<X>FormDto` pour les formulaires, `<X>Dto` pour les vues calculées (`PaymentMatchingDto`,
  `PaymentGroupDto`, `DashboardDto`). Les projections d'agrégats sont des **interfaces** dans le repository.
- **Security** : `SecurityConfig` (règles d'URL, enregistrement Entra ID), `EntraUserService` (rôle du jeton, compte),
  `CustomUserDetails` (l'utilisateur connecté : identité Entra ID + compte), trois gestionnaires qui écrivent l'audit
  (succès, échec, déconnexion). Un seul gestionnaire de chaque sorte (un second remplace le premier).

### 6.2 Repositories et requêtes
- **Constantes HQL partagées** pour ne pas dupliquer : `PaymentHistoryRepository.LATEST` (dernière ligne
  d'historique = statut courant), `PaymentRepository.CURRENT_STATUS_IS`, `SEARCH_FILTER`, `ROW_KEY`, `IN_PERIOD`.
  Une condition utilisée à deux endroits est une constante.
- **Agrégats calculés par la base** (`sum`, `count`, `group by`) avec des **projections d'interface** ; jamais
  `findAll()` puis calcul en mémoire pour un dashboard.
- **Listes en lot** : une requête `IN (:ids)` au lieu d'une requête par ligne (pas de N+1). `@EntityGraph` ou
  `join fetch` pour ce que la page affiche. Une relation **nullable** se charge avec **`left join fetch`** (un `join
  fetch` interne a déjà masqué les paiements importés sans devise d'invoice).
- **Paramètres facultatifs** : `(:p is null or …)`. Une liste `IN` vide n'est pas valide en SQL : passer un drapeau
  `filterX` et un id factice `-1`.
- **Recherche « contient »** : `lower(col) like :pattern escape '!'` avec `PageSupport.containsPattern` (échappe `%`,
  `_`, `!`). Le `lower()` est conservé volontairement (pas d'index utilisable de toute façon, et on ne dépend pas de
  la collation).
- **Suppressions en masse** : `@Modifying(flushAutomatically = true)` + `delete … where … in :ids`.
- **Pagination de groupes** : `searchRowKeys` regroupe par `ROW_KEY = coalesce(-s.idLink, s.idPayment)` (une ligne par
  groupe), puis `findByRowKeys` charge les paiements de ces lignes.
- **Séquence** : requête native `SELECT NEXT VALUE FOR dbo.seq_id_link`.
- **Nom dérivé** : le `_` d'un nom de méthode est un séparateur de chemin (`findByPayment_IdPaymentIn`) ; si le champ
  contient un `_`, écrire un `@Query` explicite.
- Hibernate 7 : `cast(s.datePayment as LocalDate)` ; `count(distinct s.client)`.
- Chaque requête nouvelle est **validée sans base** avec `RepoCheck` (12.2).

### 6.3 Services
- Ordre des contrôles d'un enregistrement : **requis** → **format / longueur / chiffres** → **existence** (clés
  étrangères choisies dans une liste) → **unicité** → **état métier** (statut, rôle, lien).
- Contrôles partagés **écrits une fois** : `PaymentService.checkLength(texte, max, nom)`,
  `checkDigits(montant, nom)`, `checkNotNegative`. Les autres services les réutilisent.
- Après **toute** mutation qui touche un paiement ou ses GP : `matchingService.recordHistory(...)` (recalcule le statut
  du paiement **et** des paiements liés ; écrit une ligne d'historique si le statut change ou s'il y a une note).
- Les valeurs facultatives vides deviennent **`null`** (`blank → null`), jamais `""`.
- Une GP appartient à un paiement ; un groupe de paiements lié partage client et statut ; les liens GP sont portés par
  le paiement le plus ancien du groupe (le « porteur »).
- `GpInvoiceService.update` recalcule le paiement qui utilise la GP **seulement si** le contenu a réellement changé
  (signature : référence, montant, devise, date).
- Ne jamais enchaîner de recalculs en cascade non voulus (chapitre 17 : « avertir plutôt que muter »).

### 6.4 Contrôleurs
- **Schéma** :
  ```java
  try {
      Entity saved = service.save(form, principal.getId());
      auditService.record("CREATE", "Entity", saved.getId(), "Entity created", before, snapshot, "SUCCESS", null);
      Flash.success(redirectAttributes, "Entity X created.");
      return "redirect:/…";
  } catch (FieldException e) {          // sous un champ
      result.rejectValue(e.getField(), "invalid", e.getMessage()); return form(model);
  } catch (BusinessException e) {       // au-dessus du formulaire ou en message de page
      Flash.error(model, e.getMessage()); return "…/form";
  }
  ```
- **Redirections [Pratique]** : **paiements** : création → liste, **édition → vue du paiement**, suppression → liste,
  délier → vue, validation d'une GP depuis la vue → retour sur la vue (`#gp-links`) ; **autres modules** (clients,
  devises, GP invoices, utilisateurs) : création et édition → liste. Le motif **POST-redirect-GET** partout.
- **Suppressions et actions qui modifient en POST** (jeton CSRF) ; jamais en GET.
- **Audit « avant »** : prendre le **snapshot avant** l'enregistrement (`AuditSnapshot.xxx(...)`) : l'entité chargée est
  modifiée sur place.
- **Filtres de liste** : paramètres `required = false`, types forts (`Integer`, `LocalDate`, `boolean` avec
  `defaultValue = "false"`), méthode privée `listUrl(...)` qui reconstruit l'URL de la liste avec les filtres actifs,
  `pageBase` (URL + `?`/`&`) pour la pagination, liste d'`ActiveFilterDto` (libellé + URL sans ce filtre) pour les
  chips.
- **Noms d'attributs du modèle** : `page`, `rows`, `statuses`, `clients`, `selectedClientIds`, `statusCode`,
  `dateFrom`, `dateTo`, `pageBase`, `activeFilters` ; message de page : `error` / `success` (par `Flash`).
- Un attribut du modèle **jamais lu** par le template est du code mort.

### 6.5 Exceptions **[Règle]**
| Exception | Quand | Effet |
|---|---|---|
| `BusinessException` | refus ou échec que l'utilisateur peut corriger | message affiché tel quel |
| `FieldException(champ, message)` | le refus concerne **un champ** (email déjà pris, rôle propre, CID déjà pris) | affiché sous le champ |
| `NotFoundException("Payment")` | l'enregistrement de la page ou de l'action n'existe pas | page **404** avec la raison (`GlobalExceptionHandler`) ; ou message de page si l'action est attrapée |
| `GpAlreadyUsedException` (sous-classe) | la GP appartient déjà à un autre paiement | message + lien « Open … » vers ce paiement |
| autre exception | **bug** | page 500 générique ; détails dans les logs |

Un contrôleur ne choisit **jamais** un champ en lisant le texte d'une exception. Ne pas lever `IllegalArgumentException`
ou `NoSuchElementException` pour un message destiné à l'utilisateur.

### 6.6 Audit **[Pratique]**
`AuditService.record(action, module, id, description, avant, après, "SUCCESS"|"FAILURE", supplément)` s'exécute dans sa
**propre transaction** (`REQUIRES_NEW`). Actions utilisées : `CREATE`, `UPDATE`, `DELETE`, `VALIDATE`, `LINK`, `UNLINK`,
`IMPORT`, `VIEW`, `LOGIN_SUCCESS`, `LOGIN_FAILURE`, `LOGOUT`. Le **module** est le nom de l'entité (`Payment`,
`PaymentDetails`, `GpInvoice`, `Client`, `Currency`, `AppUser`, `Authentication`). La description est une courte phrase
à l'anglais (« GP invoice link deleted »). Un **refus** important s'audite en `FAILURE` avec la raison. Les heures
sont stockées en **UTC** et affichées en heure locale. Toute action qui modifie des données doit être auditée.

### 6.7 Sécurité **[Règle]**
- Autorisation **à deux niveaux** : l'URL (`SecurityConfig`) **et** le service (ex. validation d'une GP : refusée à un
  non-admin même si l'URL passait). `sec:authorize` n'est qu'un confort d'affichage.
- `permitAll` : `/login`, `/error`, `/css/**`, `/js/**`, `/images/**`, `/favicon.ico`. **Toute** ressource que la page de
  connexion charge doit y figurer, sinon la redirection après connexion part vers elle (déjà arrivé avec le logo).
- Connexion : **Microsoft Entra ID** seulement (OpenID Connect, code + PKCE, un seul tenant). Mot de passe, MFA,
  blocage anti-force brute et départs sont gérés par Entra ID : l'application ne stocke **aucun mot de passe**.
  Les points d'accès Entra ID sont écrits dans `SecurityConfig` (pas de découverte au démarrage) ; sans
  `invoice.entra.*` (`ENTRA_TENANT_ID`, `ENTRA_CLIENT_ID`, `ENTRA_CLIENT_SECRET`), l'application **ne démarre pas**.
- Rôle : la claim `roles` du jeton = les **app roles** de l'application Entra ID, de valeurs exactement
  `ADMINISTRATOR` et `MEMBER` (codes de `role`) ; les deux → administrateur ; aucun → refus (`/login?norole`).
- Compte (`EntraUserService` → `AppUserService.signIn`) : retrouvé par l'**object id** Entra ID (`oid`, colonne
  `app_user.entra_object_id`), sinon par l'email s'il n'est pas encore lié, sinon **créé ACTIVE** (historique
  « Created at the first sign-in », par le système). Nom, email et rôle sont repris d'Entra ID **à chaque connexion**.
  Un compte **INACTIVE** est refusé (`/login?unavailable`) : seul blocage décidé dans l'application. Email déjà pris
  par un autre compte, claim manquante, connexion annulée : `/login?error`. Chaque refus : `OAuth2Error` dont la
  description est l'email (audit).
- Sessions (`UserSessions` + `SessionRegistry`) : un changement de **statut** (écran Users), ou un **nouveau rôle** à
  la connexion, ferme les autres sessions de l'utilisateur ; sa page suivante renvoie à `/login?expired`. Durée de
  session : 2 h (`prod`). La déconnexion ne déconnecte **que** de l'application, pas de Microsoft.
- Les secrets (`application-local.properties`, App Service + Key Vault) ne sont ni affichés ni commités.
- CSRF actif : les formulaires utilisent `th:action` ; un `fetch` POST envoie le formulaire (qui porte le jeton).
- **Content-Security-Policy** (`SecurityConfig`) : scripts, styles et polices de l'application et des CDN déjà utilisés
  (jsDelivr, Google Fonts) seulement. **Aucun script ni style inline**, aucun `on…=` : le JS d'une page à part va dans
  son propre fichier de `/js` (ex. `audit.js`, URL passée par un attribut `data-*`). Un nouveau CDN s'ajoute à la CSP.
- Fichiers joints (`AttachmentType`) : seulement PDF, PNG, JPG, Excel, Word, CSV ; l'extension doit correspondre au
  **contenu** (signature des premiers octets). Nom de stockage en UUID, chemin vérifié dans le dossier d'envoi, limite
  20 MB (page 413 dédiée). Servis avec le type de leur extension (jamais deviné), `inline` pour PDF et images,
  téléchargés sinon, avec `Content-Security-Policy: sandbox`.
- Audit : l'IP est `getRemoteAddr()` ; `X-Forwarded-For` n'est **jamais** lu par le code (falsifiable). Sur Azure, le
  profil `prod` (`server.forward-headers-strategy=native`) fait remplacer par Tomcat l'adresse du frontal App Service,
  seul accès au conteneur, par celle du client.

### 6.8 Import des relevés **[Pratique]**
- Deux formats, reconnus par l'**en-tête** : **HSBC** (Credit Amount, Debit Amount, Post Date, Narrative ; CSV ou Excel
  à une feuille ; reçu en **USD** ; les lignes sans crédit sont ignorées) et **standard** (Date, Amount, DESCRIPTION,
  REFERENCE ; CSV ou Excel à partir de la 2e feuille ; reçu en **ZAR** ; les lignes sans date sont ignorées).
- Description obligatoire : Narrative (HSBC), ou DESCRIPTION et / ou REFERENCE → « DESCRIPTION - REFERENCE ».
- Montants acceptés `1250.50`, `1,250.50`, `1.250,50` ; négatif refusé ; valeurs vides → `NULL`.
- **Aperçu = les lignes du fichier telles quelles** (pas le résultat) ; deux boutons **Import** (en haut et à côté de
  Preview) ; le bouton Import est **toujours visible** mais inactif tant qu'aucun fichier n'est choisi.
- Une ligne invalide **arrête tout** et n'enregistre rien ; le message donne **la position** et la raison.
- Les paiements importés : invoice amount = montant reçu, dans la devise reçue (décision du 24/11), sans client (sauf unallocated), statut **NOT MATCHED** (une ligne d'historique « Imported from
  <fichier> » est écrite), journal d'audit `IMPORT`.
- Le fichier choisi est gardé en **session** entre l'aperçu et l'import ; il est oublié après l'import, et dès qu'on
  ouvre une autre page que celle de l'import (`ImportSessionCleaner`, paiements et clients).
- Troisième format **unallocated** (Excel, reconnu par ses six en-têtes sur n'importe quelle feuille, testé avant
  HSBC / standard) : ZAR, description « Reference - Journal Entry », client trouvé par son **nom exact** (sinon vide),
  Finance Comments dans la note d'historique « Imported from <fichier>. Finance comments: … » (décision du 18/11).
  **Débit = argent reçu de la banque = paiement** (Originating Debit Amount, obligatoire) ; **crédit = facture GP**
  (décision du 26/11, qui inverse celle du 19/11). Les **crédits** (colonne facultative Originating Credit Amount,
  ligne sans débit) deviennent des **factures GP** (`gp_invoice`) **VALIDATED** dès l'import (une seule ligne
  d'historique) : GP ID = Journal Entry (50 caractères max ; crédit sans Journal Entry → ligne ignorée), montant = crédit, date =
  TRX Date, Finance Comments dans la note de leur 1re ligne d'historique ; un GP ID déjà existant (base ou plus haut
  dans le fichier) est sauté et signalé à l'aperçu (décision du 19/11).
  Deux fichiers unallocated, reconnus par leurs en-têtes : **ZAR** (feuille FNB : Client Name, Finance Comments) et
  **USD** (feuille Data : Originating Master Name comme nom client, Finance comment) ; montants Originating en ZAR
  ou en USD. `Finance comment` est exigé côté USD : il distingue la feuille Data de ses copies (Data (2), Detail1)
  (décision du 19/11).
  **Liaison des factures GP** : à l'import, les crédits (GP) d'un client trouvé par son nom sont liés à ses débits (paiements) du même
  fichier : ses paiements sont liés ensemble s'il y en a plusieurs (`PaymentLinkService`), puis chaque GP est liée
  au groupe (`payment_details` sur le paiement porteur), avec une ligne d'historique. Client non trouvé ou sans
  paiement dans le fichier → GP non liée (décision du 23/11).
- **Import des clients** (`/clients/import`, `ClientImportService`) : même page et même déroulé ; feuille reconnue par
  ses huit en-têtes ; CID existant → mise à jour, sinon création ; ligne sans nom ignorée ; pays inconnu → `NULL`
  (décision du 18/11).

---

## 7. Règles métier (résumé ; le détail est dans `SCENARIO.md`)
- **Statut d'un paiement** : jamais saisi. 1) aucune GP liée **ou** un paiement du groupe sans invoice amount →
  `NOT MATCHED` ; 2) au moins une GP en attente → `PENDING GP VALIDATION` ; 3) total GP < total invoice amount →
  `PARTIAL` ; 4) égal → `COMPLETED` ; 5) supérieur → `NOT RESOLVED`.
- **Ajouter une GP** : possible si l'invoice amount manque ou si le total GP est en dessous ; refusé en `COMPLETED` et
  en `NOT RESOLVED`. **Modifier / supprimer** un lien : toujours possible (sortie de `NOT RESOLVED`).
- **Une GP invoice = un seul paiement.** Message avec lien « Open … » vers le paiement qui l'utilise.
- **GP invoice** : créée `PENDING VALIDATION` ; validation **admin seulement** ; on ne « dévalide » pas ; une GP validée
  qui change réellement repasse en attente et recalcule son paiement ; suppression refusée si utilisée ; une GP
  validée ne se supprime que par un admin.
- **Paiements liés** : au moins 2 lignes, **un seul client ou des clients liés entre eux**, le plus ancien porte les liens GP, fusion de groupes avec
  avertissement, délier = le paiement revient `NOT MATCHED`, « Unlink all » supprime les liens GP du groupe ; un paiement
  lié ne se supprime pas.
- **Clients** : pays facultatif (migration `023`) ; suppression refusée s'ils ont des paiements ; CID unique ; **clients liés** (`id_link`, séquence
  `seq_client_id_link`) : lier / délier n'écrit que `id_link`, jamais une clé étrangère ; les paiements liés ont un client
  ou des clients liés entre eux ; filtrer les paiements par un client inclut les clients liés avec lui.
- **Devises** : USD ni modifiable ni supprimable ; devise utilisée non supprimable ; devise reçue USD / ZAR seulement.
- **Utilisateurs** : on ne change jamais son propre rôle ni son propre statut ; pas de suppression ; changement de
  statut historisé.
- **Devises non converties** : aucune conversion nulle part ; les montants de devises différentes sont additionnés tels
  quels (choix temporaire, signalé dans les info-bulles). Le dashboard sépare les totaux reçus par devise.

---

## 8. Messages, erreurs, confirmations

### 8.1 Où va quel message **[Règle]**
| Situation | Canal |
|---|---|
| Action irréversible (supprimer, valider, désactiver, délier) | **popup de confirmation** avant : `data-confirm="Question ? Conséquence."` sur le `<form>` |
| Saisie ou contrôle sans quitter la page | **popup formulaire** (`<dialog class="dialog">`), erreurs **dans** la popup |
| Résultat d'une action (après redirection) | **message de page** (`Flash.success` / `Flash.error`) |
| Formulaire refusé en bloc | **message au-dessus des champs** (`.form-alerts`), formulaire réaffiché avec la saisie |
| Refus lié à **un champ** | **texte rouge sous le champ** (`FieldException`) |
| État d'un enregistrement à surveiller | **bandeau** `alert-warning` / `alert-info` à l'endroit concerné |
| Page impossible | **page d'erreur** avec la raison |

### 8.2 Couleurs
Succès `--status-done` (vert), info `--status-progress` (`#608BA6`), avertissement `--status-waiting` (jaune), erreur
`--status-problem` (rouge). Couleur sur la bordure, une teinte et l'icône (ajoutée par le CSS) ; **le texte reste en
encre**. Le bouton de confirmation est **rouge** quand le bouton cliqué est `.btn-delete`, avec **Annuler** sélectionné
par défaut.

### 8.3 Rédaction
Anglais, phrases complètes terminées par un point, **sujet nommé comme à l'écran avec son identifiant**.

| Sorte | Format | Exemple |
|---|---|---|
| Refus | `Sujet cannot be done: raison. Que faire.` | `Client Acme cannot be deleted: it is used by payments. Delete these payments or give them another client first.` |
| Échec | `Sujet could not be done: raison. Que faire.` | `The GP invoice could not be created: the server did not answer. Reload the page and try again.` |
| Règle de champ | `Field is required.` / `Field must …` / `Field cannot exceed N characters.` | `Amount received must have at most 16 digits and 2 decimals.` |
| Liste devenue invalide | `Field not found: choose a … in the list.` | `Client not found: choose a client in the list.` |
| Introuvable | `Sujet not found: it does not exist or has been deleted.` | (par `NotFoundException`) |
| Succès | `<Subject> <identifier> <past participle>.` | `GP invoice S005 validated.` |
| Bandeau | `État : raison. Que faire.` | `Matching blocked: this payment has no invoice amount yet…` |
| Confirmation | `Verbe sujet identifiant ? Conséquence.` | `Delete payment ACC-1001 · 2026-11-03? Its GP invoice links, history and attachments are deleted too.` |
| Import | `The file cannot be imported: <position> has <problème>. Fix the file and import it again.` | `…CSV row 5 has an invalid amount (abc)…` |

### 8.4 Interdits
`window.alert` / `window.confirm` ; texte technique (nom d'exception, SQL, « Failed to fetch ») ; message sans raison ;
message qui diffère d'un écran à l'autre pour la même situation ; majuscules / ponctuation incohérentes ; succès sans
point final.

### 8.5 JavaScript
Une erreur réseau ou serveur affiche **une phrase complète** « … could not be …: the server did not answer. Reload the
page and try again. », dans l'alerte de la page ou de la popup.

---

## 9. UI / UX

### 9.1 Principes **[Règle]**
Sobre, **aligné, symétrique**, épuré. Palette de l'utilisateur : `#608BA6` (accent), `#313030` (encre), `#F3F3F3`
(fonds), `#FFFFFF` (surfaces). Ne pas colorier le **texte** d'un statut ni d'un montant. Pas de nouveau composant visuel
sans l'avoir comparé à l'existant. Les textes sont **génériques et alignés** d'une page à l'autre (« View list » ici,
« Open users » là, « User Management » ailleurs : interdit) ; pas de phrases verbeuses « générées par IA ».

### 9.2 Design system (`app.css`)
- **Ordre du fichier** : tokens → base → navigation → page → boutons → cartes et badges → filtres → tableaux →
  formulaires → pages (login, détail du paiement, import, audit, dashboard) → responsive. Un composant se range dans sa
  section. Pas de duplication de déclarations, pas de classe sans usage.
- **Tokens `:root`** : `--bg --surface --surface-alt --border --border-soft --ink --muted --accent --accent-hover
  --accent-tint --status-done --status-progress --status-waiting --status-problem --status-none --chart-grid
  --focus-ring --nav-bg --radius --radius-badge --shadow --pad-x --control-height --btn-action-width`. **Toute** couleur
  vient d'un token (sauf `#fff` du texte de bouton plein).
- **Composants** : `.page-container` `.page-header` `.page-title` `.title-icon` `.header-actions` `.btn-new`
  `.content-card` `.card-toolbar` `.record-count` `.filter-form` `.filter-row` `.filter-actions` `.filter-wide`
  `.filter-summary` `.filter-chip` `.toggle-chip` `.table.table-compact` `.num` `.action-buttons` `.btn-action`
  (`.btn-view`, `.btn-edit`, `.btn-delete`) `.status-badge[data-status]` `.currency-badge` `.gp-chip` `.money`
  `.amount` `.alert-*` `.dialog` `.form-card` `.form-grid` `.form-label` `.required` `.optional-label`
  `.field-error` `.panel` `.kv` `.viz-tile` `.kpi-tile` `.kpi-help` `.open-link` `.chart-wrap` `.combobox*`.
- **Boutons** : champs et boutons de filtre de 36 px (`--control-height`) ; boutons d'action de 32 px et de **même
  largeur** (`--btn-action-width`) ; « New … »
  neutre qui se **colore au survol** ; boutons principaux dans la palette (variables `--bs-btn-*`).
- **Tableaux** : `white-space: nowrap` (lignes droites, défilement horizontal **dans la carte**) ; montants à droite
  avec `font-variant-numeric: tabular-nums` ; **survol de la ligne entière**, colonne Actions comprise ; ligne
  cliquable = survol teinté + barre d'accent à gauche ; description **tronquée avec « … » et info-bulle** du texte
  complet.
- **Statuts** : `data-status="<CODE>"` ; couleur par **sens** (vert terminé : COMPLETED, VALIDATED, ACTIVE, SUCCESS ;
  bleu en cours : PARTIAL ; jaune en attente : PENDING* ; rouge problème : NOT RESOLVED, FAILURE ; gris : le reste) avec
  **icône** (check-circle-fill, circle-half, hourglass-split, x-circle-fill, circle, dash-circle, slash-circle).
- Le bloc `@media` de 992 / 768 / 576 px adapte les grilles ; garder une marge latérale de 14-20 px.

### 9.3 Gabarits de pages
**Liste** : fil d'Ariane (`Home > Module`) ; en-tête (titre « <Entity> list » + courte description + actions « New … »
/ « Import ») ; messages (`flash`) ; carte : barre d'outils (titre + compteur), **formulaire de filtres**, résumé
(`fragments/filter :: summary` : N résultats + chips + Clear all), tableau, pagination. Tri par colonne (`data-sortable`).
**Formulaire** : carte `form-card` ; en-tête (icône, titre, une phrase) ; `.form-alerts` ; champs en `form-grid`
(1 à 3 colonnes, **dans l'ordre de la liste**) ; indication « Optional » ou `*` ; pied avec **Cancel** et **Save**.
**Vue** : tuiles de matching en haut, puis blocs repliables / paginés (GP links 5 par page, historique 5 par page),
actions **Edit** dans le bloc concerné. **Popup** : `<dialog class="dialog">` natif (Bootstrap JS non chargé).

### 9.4 Listes et filtres **[Règle]**
- **Une seule ligne de filtres** quand c'est possible ; sinon deux lignes alignées en grille : ce qui est « sous » une
  colonne est **exactement** sous elle (ex. liste de paiements : ligne 1 = Clients | Countries | Status | Currency received,
  puis sous ces deux derniers une ligne de pastilles « Without client » · « Without invoice amount » · « Linked
  payments » ; ligne 2 = Payment date from | to |
  boutons Filter / Reset / Link payments sur deux colonnes).
- **Requêtes en base**, bouton **Filter** et **Reset** ; jamais de recherche déclenchée par Entrée en JS.
- Recherche client : **nom ou CID**, affichés `nom - CID` ; sélections multiples avec **boîte de
  recherche** (`data-select-search`), un clic sur une option bascule la sélection.
- Un filtre actif = une **chip** qu'on retire d'un clic ; les filtres sont **conservés** d'une page à l'autre.
- Pas de filtre inutile (le min / max de montant a été retiré).
- Pagination **côté serveur** : listes 10, sous-tableaux 5 ; page hors limites ramenée dans la plage (`PageSupport`).
- Tri par colonne : en JS, **sur les lignes de la page affichée seulement** ; une colonne à la fois ; les vides en
  dernier ; les lignes rattachées (paiements d'un groupe, détails d'audit ouverts) suivent leur ligne.
- Liste des paiements : **un groupe lié = une ligne mère** dépliable (date minimale, client commun, totaux) ; mode
  « Link payments » avec cases à cocher, sélection gardée en `sessionStorage`.

### 9.5 Formulaires **[Règle]**
Compacts, fluides, faciles à remplir. Montant et devise **sur une ligne** (`input-group`). USD **proposé en premier**
dans les listes de devises. Champs obligatoires `*`, facultatifs « Optional ». Zone de note **sur une seule ligne**.
Placeholders cohérents : client « Name or bank account number, as given by the bank » ; CID « Client ID in the
internal system, can be entered later » ; montants `0.00`. Le **choix d'un seul enregistrement** (une GP invoice) se
fait par une **barre de recherche à suggestions** (`data-combobox`) qui **affiche le choix dans la barre** ; un **filtre**
utilise la sélection multiple avec recherche. Le formulaire refusé est réaffiché avec la saisie et la raison.

### 9.6 Formats et affichages **[Règle]**
Montant `1,234,567.89` (Thymeleaf : `#numbers.formatDecimal(x, 1, 'COMMA', 2, 'POINT')`) avec le **code de devise** dans
un badge juste après ; compteur `1,234` (`formatInteger`) ; date `yyyy-MM-dd` (`#temporals.format`) ; valeur absente :
« None » (montants) ou « Not provided » (client / pays) ; pays en **texte simple** (jamais dans un badge) ; rôle en
texte simple ; **identifiants techniques non affichés** (pas d'id client dans la liste des clients). Statuts en
capitales. Les chiffres du dashboard n'ont pas de redondance.

### 9.7 Vocabulaire des liens et boutons **[Règle]**
Liens vers une liste : « **Open payments** » (toujours « Open … »). Boutons : New <entity>, Edit, Delete, Save,
Cancel, Filter, Reset, Import, Preview, Validate, Activate / Deactivate, Link payments / Link (N) / Confirm link,
Unlink / Unlink all, View table / View chart, Export report, Log in with Microsoft, Log out. Pas de synonymes.

### 9.8 JavaScript (`app.js`) **[Pratique]**
- Un **bloc par fonctionnalité**, chacun dans une IIFE précédée d'un commentaire qui dit : l'attribut déclencheur, le
  comportement, les cas limites.
- Branchement par **attributs `data-*`** : `data-confirm`, `data-dialog-open` / `data-dialog-close`, `data-select-search`,
  `data-combobox`, `data-quick-gp`, `data-sortable`, `data-link-*`, `data-chart`, `data-view`, `data-view-toggle`,
  `data-href`, `data-group-toggle` / `data-group-child`, `data-import`, `data-kpi-carousel` / `data-kpi-slide` /
  `data-kpi-step` / `data-kpi-position`. Pas de `onclick` inline (interdit par la CSP).
- Pas de framework ; le JS de Bootstrap **n'est pas chargé** (popups = `<dialog>`).
- Tout accès à `sessionStorage` dans un `try/catch`. Tout `fetch` gère l'erreur avec une phrase complète.
- Accessibilité : `role`, `aria-expanded`, `aria-label`, `aria-sort`, focus visible, **clavier** (Entrée / Espace / flèches /
  Échap), `prefers-reduced-motion` respecté pour les graphiques.
- Les textes non ASCII s'écrivent en échappements (`…`).
- Sans Chart.js (CDN bloqué), le tableau reste affiché (repli prévu).

### 9.9 Dashboard et dataviz **[Règle]**
- **Toujours filtré par date** ; **par défaut le mois en cours** ; raccourcis This month / Last month / Last 3 months /
  This year ; paramètres `from` / `to` en ISO ; dates inversées échangées.
- **Peu d'éléments, sans redondance** : 4 KPI de volume + 4 KPI de matching, 3 graphiques (Matching status, Top clients,
  Payments per day / week / month). Ajouter ou retirer librement mais sans surcharger.
- **KPI** = libellé, valeur (chiffres **proportionnels**), légende, et un lien **« Open payments »** quand une liste
  correspond. Définition peu évidente → icône `ⓘ` avec explication au survol et au clavier.
- **Graphiques** : barres fines (épaisseur max 24, bout arrondi 4, base carrée), grille discrète, **une seule couleur**
  (`#608BA6`) sauf pour les statuts (couleur du statut) ; tooltips avec nombre et part ; **table jumelle** avec
  « View table » / « View chart » ; **un clic sur une barre, une part ou une ligne ouvre la liste des paiements déjà
  filtrée** ; légende nécessaire pour un camembert ; zéro valeur affichée et non masquée.
- Les montants de devises différentes ne s'additionnent pas. Les totaux reçus sont **par devise reçue** ; Allocated /
  Unallocated sont **par devise de l'invoice amount** (décision du 26/11), une devise à la fois dans la même tuile,
  USD d'abord, avec « ‹ 1 / N › » pour passer à la suivante (`data-kpi-carousel`).
- Palette : valider les couleurs par le validateur du skill `dataviz` ; le jaune d'attente n'a pas assez de contraste
  seul : toujours avec **icône + libellé**.
- Le skill `dataviz` fixe les valeurs par défaut ; **une demande explicite de l'utilisateur l'emporte** (camembert).

### 9.10 Accessibilité et responsive
Libellés liés aux champs, texte jamais seul en couleur, focus visible, contrastes, cibles de clic suffisantes, grilles
qui s'empilent sous 576 px, tableaux qui défilent dans leur carte.

---

## 10. Nommage

### 10.1 Java
| Élément | Convention |
|---|---|
| Entité | nom singulier PascalCase (`Payment`, `GpInvoice`) ; champ clé `idPayment` ; colonnes par `@Column(name=…)` |
| Repository | `<Entité>Repository` ; méthodes dérivées `findBy…`, `findWithRelationsBy…` ; agrégats `sum…`, `count…` |
| Service | `<Domaine>Service` |
| Contrôleur | `<Domaine>Controller` ; méthodes `list`, `createForm`, `edit`, `save`, `delete`, `view` |
| DTO | `<X>FormDto`, `<X>Dto` ; classes imbriquées `Part`, `Bucket`, `Received` |
| Constantes | `UPPER_SNAKE` (`NOT_MATCHED = "NOT MATCHED"`, `TABLE_PAGE_SIZE`, `LIST_PAGE_SIZE`) |
| Méthodes de contrôle | `check…` (`checkLength`) ; booléens `is…` / `has…` / `can…` |
| Paramètres d'URL | camelCase (`clientIds`, `currencyId`, `statusCode`, `dateFrom`, `withoutClient`, `used`) |

### 10.2 Web
URLs en **kebab-case pluriel** (`/gp-invoices`, `/audit-logs`) ; vues `templates/<module>/{list,form,view}.html` ;
fragments dans `templates/fragments/` ; classes CSS en kebab-case ; attributs `data-*` en kebab-case ; variables CSS
`--nom-en-kebab`.

### 10.3 Vocabulaire de l'interface (anglais)
| Concept | Libellé | À éviter |
|---|---|---|
| Paiement reçu de la banque | **Payment** | Spreadsheet |
| Facture du système interne | **GP invoice** (identifiant saisi : **GP ID**) | GP, invoice (seul) |
| Lien paiement / GP | **GP invoice link** | GP details |
| Nom donné par la banque | **Client** | Customer |
| Identifiant interne du client | **CID** (CID001) | Client ID, Account number |
| Montant facturé | **Invoice amount** | Invoice |
| Montant reçu | **Amount received** (devise : **Currency received**) | Received (seul) |
| Retenue | **WHT** | Tax |
| Total des GP liées / non couvert | **Allocated** / **Unallocated** | Not covered |
| Rapprochement | **Matching** | Reconciliation |
| Lier / délier | **Link / Unlink** | Merge |
| Statut | **Status** (valeurs en capitales) | State |
| Listes | « <Entity> list » (Payment list, GP invoice list…) | variantes |
| Date du paiement | **Payment date** | Created |
| Absence | **None**, **Not provided** | N/A, - |

### 10.4 Statuts (codes)
Paiement : `NOT MATCHED`, `PENDING GP VALIDATION`, `PARTIAL`, `NOT RESOLVED`, `COMPLETED`. GP invoice :
`PENDING VALIDATION`, `VALIDATED`. Utilisateur : `ACTIVE`, `INACTIVE`. Audit : `SUCCESS`, `FAILURE`. Import : `IGNORED`
(ligne ignorée).

### 10.5 Protocole de renommage **[Règle]**
Un renommage décidé (ex. spreadsheet → payment) se déroule ainsi : **1)** demander la **liste exacte** des noms ; **2)**
fixer le **périmètre** (« côté client seulement » = messages, HTML, JS ; ou « jusqu'au métier et à la base » =
entités, repositories, méthodes, URLs, tables, colonnes, contraintes, scripts, harnais, documents) ; **3)** savoir ce qui
est **gardé** (ex. `gp_id` / `reference`) ; **4)** décider migration ou `table.sql` seulement ; **5)** attendre le **« go »** ; **6)**
`grep` de l'ancien nom dans **tout** (y compris commentaires, messages, noms de méthodes `set…`, tests, documents)
jusqu'à zéro résultat ; **7)** compiler, valider les repositories, comparer les colonnes d'entités à `table.sql`,
rendre toutes les pages. **Les messages et les noms de méthodes sont compris** (« n'oublie pas les messages, les méthodes
set… »).

Historique des renommages : spreadsheet → payment, spreadsheet_details → payment_details, `invoice_id` retiré de
`payment`, « created » → `date_payment`, GP ID → GP invoice (libellé).

---

## 11. Qualité de code

### 11.1 Code inutile **[Règle]** (à vérifier à chaque changement)
- méthodes, champs privés, constantes, classes, **imports**, variables jamais utilisés ;
- **appels** inutiles, **affectations** inutiles, **`set`** inutiles, **constructeurs** inutiles ;
- attributs du **modèle** jamais lus par le template ; données envoyées à la vue et non utilisées ;
- **classes CSS** sans usage dans les templates / JS ; déclarations CSS dupliquées ;
- paramètres de méthode ou de fragment non utilisés ; code commenté ; `TODO` oubliés.
Outils : `deadcode.py` (6 contrôles) + boucle « CSS inutilisé » (12.2). Faux positifs connus : `gp-c0` / `gp-c1` (classes
construites dynamiquement), `label` de `DashboardController.Period` (getter Lombok), méthodes de contrôleur appelées par
Spring.

### 11.2 Refactoriser **[Règle]**
**Seulement** ce qui présente des incohérences, des redondances ou un non-respect de la norme. Pas de grande
réorganisation, pas de création massive de fichiers ni de fragments. Un changement à la fois, comportement inchangé,
vérifié.

### 11.3 Style
Java 21, indentation 4 espaces, accolades toujours, une classe par fichier, Javadoc **courte qui dit le pourquoi** (en
anglais) sur toute classe, méthode ou constante non triviale, pas de commentaire qui répète le code. `final` pour les
champs de DTO. Lombok : `@RequiredArgsConstructor` pour l'injection, `@Getter` / `@Setter` / `@AllArgsConstructor` pour
les DTO. Expressions Thymeleaf lisibles ; si une expression devient longue, la préparer dans le contrôleur ou le DTO.

### 11.4 Valeurs absentes
Nul = `null` partout : base, entité, DTO, import, affichage (« None »). Un champ texte facultatif vide est `null`. Un
montant absent n'est jamais `0`. Une paire facultative (invoice amount + devise) est **les deux ou aucun**.

---

## 12. Vérification et tests

### 12.1 Principe **[Pratique]**
Il n'y a **aucun test automatisé** dans le dépôt (seulement le test de contexte Spring par défaut, qui exige la base).
La vérification passe par un **harnais** dans le dossier temporaire de session (le scratchpad), **volatil** : s'il a
disparu, le reconstruire (voir 12.6) ou, mieux, le versionner (proposition P1). **Toute** livraison est vérifiée par au
moins : compilation, validation des repositories, rendu de toutes les pages, et les tests de règle concernés.

### 12.2 Outils du harnais (`scratchpad/render`, `scratchpad/compile-check`)
| Outil | Rôle |
|---|---|
| `compile-check/` | copie du projet : `mvn -q -o compile` (hors ligne) ; `full-cp.txt` = classpath complet |
| `RenderAll` | rend **toutes** les vues Thymeleaf avec le dialecte de sécurité et des données factices (≈ 54 scénarios) ; détecte aussi les fautes d'expression |
| `RepoCheck` | construit les 16 repositories **sans base** : valide les noms dérivés et compile chaque `@Query` |
| `HqlCheck` / `SqlCheck` | validation de HQL isolé / de SQL |
| `SchemaCheck` | compare les colonnes des entités à `table.sql` (indispensable avec `ddl-auto=validate`) |
| Tests de règle (faux repositories par `Proxy`) | `LinkCheck` (liaison, 23 cas), `GpCheck` (GP, 18), `AccountCheck` (comptes, 8), `StatusCheck` (statuts, 6), `InvoiceRuleCheck` (matching sur invoice amount, 8), `AccountNumberCheck` (unicité, 5), `ImportCheck` (formats, erreurs), `Rules` / `QuoteCheck` |
| `deadcode.py` | méthodes sans référence, attributs de modèle non lus, imports inutiles, champs privés inutilisés, constantes |
| boucle « CSS inutilisé » | pour chaque classe de `app.css`, `grep -w` dans templates et JS |
| contrôle JS | accolades / parenthèses / crochets équilibrés (pas de node) |
| validateur du skill `docx` | XSD de `DOCUMENTATION.docx` (`defusedxml` et `lxml` requis) |
| contrôle indépendant de `fictif.sql` | recalcule chaque statut final avec les règles de l'appli et le compare à l'historique généré |

### 12.3 Quoi lancer selon le changement
| Changement | Minimum |
|---|---|
| Template / CSS | compilation, `RenderAll`, CSS inutilisé, lecture du HTML rendu des zones touchées |
| JavaScript | équilibrage + **liste de test manuel** (12.5) |
| Requête / repository | compilation, `RepoCheck` |
| Entité / colonne | compilation, `RepoCheck`, `SchemaCheck`, scripts SQL relus |
| Règle de service | test de règle (ajouter les cas), compilation |
| Import | `ImportCheck` (ajouter les cas d'erreur) |
| Dashboard | `RepoCheck`, `RenderAll` (scénarios plein **et** vide) |
| Message | `RenderAll` et grep des anciens libellés |
| Données de test | contrôle indépendant de `fictif.sql` |

### 12.4 Ce qui n'est PAS vérifiable ici (à dire)
JavaScript exécuté (ni node ni navigateur), scripts SQL contre un vrai SQL Server (jamais exécutés par l'assistant),
requêtes sur de vraies données, connexion réelle, rendu visuel exact (alignements, couleurs), impression / Word
(LibreOffice et pandoc absents). Annoncer ces limites **dans le rapport** et donner les contrôles manuels.

### 12.5 Liste de test manuel (à donner après une modification d'interface)
Redémarrer l'application (l'IDE ne copie pas toujours les ressources dans `target/classes`) puis :
1. Se connecter (compte actif, inactif, mauvais mot de passe).
2. Dashboard : période par défaut, raccourcis, clic sur une barre / une part / une ligne, View table ↔ View chart,
   info-bulles `ⓘ`, bouton Export report.
3. Liste des paiements : filtres (dont les deux pastilles), chips, pagination avec filtres conservés, tri par colonne,
   clic sur une ligne, survol de la ligne entière, mode Link payments (sélection entre pages), aperçu, confirmation.
4. Vue d'un paiement : tuiles, GP links et total, ajout d'une GP par la barre de recherche (taper, flèches, Entrée,
   clic ; texte sans choix), popup New GP invoice, validation (admin), Edit d'un lien, Delete, notes, historique.
5. Popups de confirmation : texte, bouton rouge pour Delete, Annuler par défaut, Échap.
6. Import : choix de fichier, Preview, les deux boutons Import, fichier invalide, ligne sans description.
7. Formulaires : champs requis / facultatifs, refus (message sous le champ), saisie conservée.
8. Audit (admin) : filtres, ligne dépliable, plusieurs ouvertes.
9. Users (admin) : nom, email et rôle en lecture seule, statut, Activate / Deactivate, impossibilité sur soi-même.
10. Écrans étroits (< 576 px).

### 12.6 Reconstruire le harnais si le scratchpad a disparu
Copie du projet dans un dossier temporaire + `mvn -q -o compile` ; classpath : `mvn dependency:build-classpath` est
**indisponible hors ligne**, construire `full-cp.txt` à la main depuis `~/.m2` ; `$JAVA_HOME/bin/java` (JDK 21) car le
`java` du PATH est la version 8 ; Python 3 est disponible, pas node.

---

## 13. Documentation

| Document | Quand le mettre à jour | Comment |
|---|---|---|
| `SCENARIO.md` | une règle métier, un écran ou un KPI change ; une migration est ajoutée | **petites retouches ciblées** (l'utilisateur reformate le fichier : ne pas le réécrire) ; français |
| `DOCUMENTATION.docx` | tout comportement visible par un utilisateur change | régénéré par le générateur (13.1) |
| `CONVENTION.md` (ce fichier) | une convention, un piège ou une décision du projet change | retouches ciblées |
| `SKILL.md` | une bonne pratique générale est apprise (valable hors de ce projet) | retouches ciblées |
| `docs/workflow-payment-matching.md` | **obsolète** : décrit l'ancien matching (montant reçu, `invoice_id`) | remplacé par `SCENARIO.md` (proposition P3) |

### 13.1 Générer `DOCUMENTATION.docx`
Le document part du **modèle Word de l'équipe** (styles, en-tête, pied de page, numéros de page, sommaire). Le fichier
`template.docx` a été **supprimé du dépôt** : utiliser `DOCUMENTATION.docx` lui-même comme modèle (mêmes styles) ou
demander le modèle. Le contenu est une liste de blocs (`h1`, `h2`, `h3`, `p`, `bullets`, `steps`, `table`, `shot`,
`note`, `important`, `tip`) dans un fichier Python, assemblé en XML par un second script (styles du modèle,
`BrandedDefaultTable`, `Heading1-3`, `ListParagraph`, numérotations redémarrées par liste, champ de sommaire, cadres de
capture en pointillés).
- Règles de contenu : **anglais** ; plan : introduction (termes, statuts, messages, limite des devises), démarrage,
  guide **par utilisateur** puis **par fonctionnalité**, référence des messages, annexe des limites ; chaque
  scénario a un tableau **situation → message → que faire** ; **un emplacement de capture** par écran important (numéroté,
  légendé « Figure n – … ») ; libellés de boutons **exactement** ceux de l'écran (vérifiés avec les templates).
- Après génération : **valider le XSD** (script `validate.py` du skill `docx` avec le modèle en `--original`), copier à la
  racine.
- À l'ouverture, Word propose de mettre à jour les champs : répondre **Oui** (sommaire). Ne pas piloter Word par COM
  (déjà bloqué sur une question et laissé un processus caché).
- Le rendu visuel n'est pas vérifiable ici : le dire.

### 13.2 `fictif.sql`
Généré par un script Python à graine fixe (mêmes données à chaque génération). Toute règle qui change (nouvelle colonne
`NOT NULL`, nouveau statut) **impose de régénérer** et de rejouer le contrôle indépendant. Il contient un bloc
**REPAIR** (descriptions manquantes d'anciennes versions) et un bloc **CLEANUP** commentés.

### 13.3 Mémoire
Les mémoires de l'assistant (`invoice-conventions`, `invoice-user-preferences`) résument ce fichier ; le garder cohérent.

---

## 14. Git et collaboration **[Règle]**
- **Ne pas commiter ni pousser** sauf demande explicite. Ne pas indexer (`git add`). Aucune opération destructrice.
- Vérifier `git status` / `git log` avant d'éditer : l'utilisateur commite souvent entre deux messages. Une fusion qu'il
  fait peut apporter des fichiers d'un collègue (ex. l'audit) : **ne pas les casser**, réappliquer notre travail autour.
- Fusion d'une autre branche (ex. `features/import`) : **tout prendre, garder notre nommage**.
- Quand un commit est demandé : messages en **anglais**, une ligne d'objet à l'impératif (« Add period analytics and
  payment filters ») + un paragraphe ; terminer par la ligne d'attribution donnée par le contexte ; en pull request,
  la ligne « Generated with Claude Code ».
- Ne jamais défaire ce que l'utilisateur a fait (suppression de `template.docx`, reformatage de `SCENARIO.md`).
- Des fichiers sensibles (secrets, relevés bancaires réels) ne se commitent pas : voir P6.

---

## 15. Environnement et outillage

| Sujet | Règle / piège |
|---|---|
| Système | Windows 11, chemin OneDrive avec espaces et noms courts `TSIKY~1.RAK` ; outil Bash (Git Bash) **et** PowerShell ; le répertoire courant est réinitialisé entre les appels |
| Java | JDK **21** via `$JAVA_HOME/bin/java` ; le `java` du PATH est la version 8 |
| Maven | hors ligne (`-o`), **uniquement** dans la copie scratchpad ; pas de `mvn dependency:build-classpath` hors ligne |
| Python | Python 3 disponible pour les scripts ; **node, pandoc, LibreOffice, pdftoppm absents** |
| IDE | VS Code n'installe pas toujours les ressources dans `target/classes` : un template « introuvable » ou périmé vient souvent de là (cache Thymeleaf désactivé, lit `target/classes`) |
| devtools | un redémarrage pendant une compilation peut laisser un bean introuvable : redémarrage propre |
| Écriture de fichiers | heredoc Bash cassé par apostrophes / antislashs / `\u` → fichier de script écrit avec `Write` ; l'outil `Write` transforme les échappements `\uXXXX` en vrais caractères ; `sed -i` et `Edit` peuvent changer les fins de ligne |
| Fins de ligne | tout est en **CRLF** (`file` pour contrôler) |
| Suppression | `rm` peut être bloqué : **déplacer** vers le scratchpad ; ne jamais écrire les sorties du harnais dans `src/` (32 pages parasites déjà créées) |
| Permissions | un refus (ex. arrêter un processus Word) : **ne pas contourner** ; décrire et laisser décider |
| Fichiers verrouillés | un fichier ouvert dans Word (`template.docx`) refuse l'écriture / la lecture : travailler sur une copie |
| Chemins dans les outils | chemins absolus ; entourer de guillemets ; utiliser `cygpath -w` pour Java / Python depuis Bash |

---

## 16. Pièges rencontrés (catalogue)

### 16.1 Thymeleaf
- `th:replace` passe **avant** `th:if` : envelopper dans `th:block` pour conditionner un fragment.
- `param` est un mot réservé : paramètre de fragment renommé (`pageParam`).
- Mode restreint : `th:data-confirm` contenant « new … » est refusé → reformuler ou utiliser `th:attr`.
- `th:attr` **supprime** un attribut dont la valeur est `""` → utiliser une valeur sentinelle (`'none'`).
- `@{${expr}}` pour une URL calculée ; `th:field` fonctionne aussi sur `<input type="hidden">`.
- Une expression qui plante dans un fragment appelé de nombreuses fois : **rendre toutes les pages** pour la voir.

### 16.2 Spring / JPA
- `ddl-auto=validate` : toute différence entité ↔ table échoue au démarrage → `SchemaCheck`.
- Nom dérivé avec `_` dans le champ → `@Query` explicite.
- `join fetch` interne sur une relation nullable masque des lignes → `left join fetch`.
- Session ouverte pendant la vue (open-in-view) : l'entité chargée est **mutée en place** → snapshot d'audit **avant**.
- Hibernate 7 : pas de `SchemaExport` ; `metadata.collectTableMappings()` pour comparer les tables.
- `@Modifying` sans `flushAutomatically` laisse des écritures non vidées avant le `delete`.
- Un `DataIntegrityViolationException` (suppression d'une ligne référencée) doit être **attrapé** et converti en message.
- La limite de 20 MB déclenche une exception multipart → page 413 dédiée.

### 16.3 Spring Security
- `hasRole("ADMINISTRATOR")` ↔ autorité `ROLE_ADMINISTRATOR`.
- Les refus de `EntraUserService` sont des `OAuth2AuthenticationException` (code `no_role`, `inactive_account`...) :
  `AuditAuthenticationFailureHandler` choisit le message d'après le code ; un seul gestionnaire de succès / échec.
- Le principal est un `CustomUserDetails` (implémente `OidcUser`) : `@AuthenticationPrincipal CustomUserDetails`
  reste valable partout ; dans un test, `oidcLogin()` donne un autre type (utiliser `authentication(...)`).
- `/images/**` doit être public, sinon la redirection post-connexion part vers l'image du logo.
- `DefaultWebSecurityExpressionHandler` n'existe plus (Security 7) : le harnais utilise un gestionnaire dédié.
- `sec:authorize` = affichage seulement.

### 16.4 SQL Server
Voir 5.4 : `ALTER COLUMN` bloqué par un index, séquence à `GRANT`, `GO` et variables, port 1434, index unique filtré pour
les colonnes nullables, scripts qui listent puis `THROW`.

### 16.5 Front
- Un `<select multiple>` ne se désélectionne pas au clic simple : script « un clic bascule ».
- `:has()` est utilisé pour l'état « coché » des pastilles et le débordement des cartes avec liste (navigateurs récents).
- Une carte `overflow: hidden` rogne une liste déroulante absolue → la carte du formulaire qui contient une barre de
  recherche passe en `overflow: visible`.
- Les `<dialog>` natifs demandent `showModal()` / `close()` et gèrent Échap.
- Chart.js : `maintainAspectRatio: false` + conteneur de hauteur fixe ; les étiquettes longues sont tronquées sur
  l'axe (info-bulle complète).
- Un `fetch` POST doit porter le jeton CSRF (le formulaire le contient).

### 16.6 Processus
- Écraser un fichier modifié par l'utilisateur (reformatage Markdown, fusion d'un collègue).
- Annoncer « fait » sans exécuter la vérification.
- Généraliser une remarque à moitié (la répéter deux fois à l'utilisateur).
- Laisser la logique côté écran seulement.
- Créer beaucoup de fichiers / de fragments quand l'utilisateur veut peu de fichiers.
- Changer le comportement du matching pendant un sprint « tables seulement ».
- Réutiliser un vieux texte de message au lieu du format « quoi : raison. que faire. ».

---

## 17. Décisions anciennes à ne pas perdre : le taux de change

L'implémentation a été **construite puis abandonnée** par l'utilisateur (09/11, « sans retour »). Elle reviendra en
sprint. Ce que l'utilisateur avait décidé (à **reconfirmer** avant de recoder ; les questions ouvertes sont dans
`SCENARIO.md`, § 10) :
- Table `exchange_rate` : **`date_start` seulement** (pas de colonne de période / fin), deux devises dont la **première
  est la référence** (1 unité de la première = X de la seconde, taux d'**achat**).
- Référence **USD seulement** : on ne configure que « à telle date, 1 USD vaut … de cette devise ».
- `date_start` est un horodatage utilisé comme **intervalle** : un taux vaut jusqu'au suivant (13/08 : 16,3 ; 15/08 :
  16,4 ; le 14/08 vaut 16,3 ; si on ajoute 14/08 = 16,0, la règle de l'heure de transaction s'applique).
- Colonne `exchange_rate_id` sur le détail de paiement : **clé étrangère jamais modifiée, jamais supprimée** ; changer
  un taux affiche un avertissement des conséquences ; **ajouter un taux ne change aucun lien GP existant**, il n'agit
  que sur les prochains.
- **Aucune mise à jour en cascade, aucun recalcul à l'ajout d'un taux** : on **prévient** l'utilisateur (« tels GP
  invoices peuvent être mis à jour ») et c'est tout ; le recalcul est automatique au chargement.
- À l'ajout d'une GP : le taux utilisé est **proposé**, avec un bouton pour en ajouter un (popup avec un curseur qui
  ajuste le montant de la GP) ; si les deux devises sont identiques, **aucune suggestion** : tout est remis en dollar.
- Menu Currencies : bouton d'action **View Exchange Rates** ; on ne supprime pas une devise qui a des taux ; **on ne
  supprime JAMAIS USD**.
- Affichage : dans « GP invoice links », montant en **USD** et taux + date dans **une seule colonne** (détails au
  survol) ; Allocated / Unallocated en **USD dès le départ**.
- Le **taux de change n'est pas le problème principal** : un contrôle métier d'abord (devise reçue USD / ZAR, GP de
  devises variées ramenées au dollar si elles diffèrent de la devise reçue).

---

## 18. Propositions **[À valider]**

Chacune est une idée de l'assistant, **non décidée**. Priorité : A = important, B = utile, C = confort. Effort : S / M / L.

### 18.1 Ce que j'ai relevé dans le dépôt (écarts à corriger)
| # | Constat | Proposition | Prio / effort |
|---|---|---|---|
| P1 | Le harnais de vérification et les générateurs (`fictif.sql`, `DOCUMENTATION.docx`) vivent dans un dossier **temporaire** de session | les versionner (`tools/verify`, `tools/generate`) ou les transformer en vrais tests | A / M |
| P2 | Aucun test automatisé ; le seul test exige la base | tests JUnit des services (faux repositories ou base de test) pour le matching, la liaison, l'import, les contraintes | A / L |
| P3 | `docs/workflow-payment-matching.md` décrit l'**ancien** matching (montant reçu, `invoice_id`) | le supprimer ou le remplacer par un renvoi vers `SCENARIO.md` | A / S |
| P4 | `README.md` ne contient que « # invoice » | y mettre : installation (ordre `init` → `table` → `data` → `fictif`), lancement, structure, liens vers les 4 documents | A / S |
| P5 | `application.properties` est ignoré (secrets) : aucun modèle ; `spring.thymeleaf.cache=false` ; pas de profils | ajouter `application-example.properties` (sans secret) + profils `dev` / `prod` (cache activé, cookie `secure`, dossier d'envoi absolu) | A / S |
| P6 | Deux **relevés Excel** (`Customer Receipts 2026 (1).xlsx`, `HSBC Customer Receipts 2026.xlsx`) sont **versionnés** à la racine | vérifier qu'ils ne contiennent pas de données réelles (clients, comptes, montants) ; sinon les retirer de l'historique ou les remplacer par des exemples fictifs | A / S |
| P7 | Le format de montant est implémenté **4 fois** (Thymeleaf ×28, `String.format` ×2, JS ×6) | un utilitaire Java et un objet d'expression Thymeleaf uniques ; en JS une fonction unique | B / M |
| P8 | Les statuts sont des **chaînes** dans les services (`"NOT MATCHED"`) | enums `PaymentStatusCode`, `GpInvoiceStatusCode` (valeur = code de base), couleur CSS générée / vérifiée | B / M |
| P9 | `UserFormDto` utilise Bean Validation, les autres formulaires non | une seule approche : contrôles dans les services (garder `@Valid` seulement si on l'étend partout) | B / S |
| P10 | `PaymentController` (434 lignes) mélange liste, vue, enregistrement, import, pièces jointes | extraire `PaymentImportController` et `PaymentAttachmentController` | B / M |
| P11 | Nommage des index uniques : `UQ_client_cid` vs `UX_payment_details_gp_invoice_id` | `UQ_client_cid` a été renommé par la migration `022` mais garde `UQ_` ; renommer en `UX_` par une migration (à lancer par l'utilisateur) ou documenter l'écart | C / S |
| P12 | `date_payment` est `DATETIME2` alors que l'heure n'est plus affichée (hack « garde l'heure si le jour ne change pas ») | passer la colonne en `DATE` (migration + entité + `LocalDate`) | B / M |
| P13 | Messages dispersés (≈ 70 littéraux) | catalogue `messages.properties` + `MessageSource` ; test qui vérifie le format « quoi : raison. que faire. » | B / L |
| P14 | Coverage d'audit inégal : certains refus sont audités en `FAILURE`, d'autres non | inventaire des actions qui modifient des données + règle « succès **et** refus » + test | B / M |
| P15 | Fichiers joints : supprimés du disque avec leur paiement depuis le 18/11, mais les anciens orphelins et ceux de `reset.sql` restent | tâche de nettoyage des orphelins ou archivage | C / S |
| P16 | Filtre par statut = sous-requêtes corrélées sur l'historique (`LATEST`) | si les volumes montent (> 100 000 paiements) : colonne dénormalisée `current_status_id` tenue par `recordHistory` | C / L |
| P17 | Pas de verrouillage optimiste | `@Version` sur `Payment` et `GpInvoice` pour les modifications concurrentes | B / M |
| P18 | Bibliothèques par **CDN sans `integrity`** | auto-héberger Bootstrap / Chart.js / icônes, ou ajouter SRI | B / M |
| P19 | Aucun contrôle de style automatique | script `check` (CRLF, ≤ 120 colonnes, pas de `<style>`, pas de couleur en dur dans les templates, pas de `alert(`, CSS inutilisé, gabarit des messages) | B / S |
| P20 | Pas d'intégration continue | GitHub Actions : compilation, tests, `check` | C / M |
| P21 | Le JS n'est jamais exécuté dans les vérifications | tests de navigateur (Playwright) pour tri, barre de recherche, popups, mode liaison | B / L |
| P22 | Les migrations sont numérotées à la main (collision déjà arrivée) | Flyway ou Liquibase, ou au moins une table `schema_version` et un script d'application | C / M |
| P23 | Journalisation non cadrée | convention SLF4J (niveaux, jamais de données sensibles), identifiant de corrélation pour relier une page 500 à son journal | C / S |
| P24 | Tri par colonne limité à la page | si besoin, tri **serveur** avec liste blanche de colonnes (`sort`, `dir`) | C / M |

### 18.2 Conventions que je propose d'ajouter (au-delà de ce qui existe)
1. **Définition de terminé** (chapitre 19.3) obligatoire pour chaque tâche.
2. **Fiche « rappel de règle »** : avant de coder une règle risquée, écrire en 5 lignes la règle reformulée, ses cas
   limites et les écrans / tables touchés, et la faire valider.
3. **Table des vocabulaires** versionnée (10.3) et **script d'inventaire des libellés** (boutons, titres, liens) pour
   détecter les divergences automatiquement.
4. **Pas de nouvelle dépendance** (Maven, npm, CDN) sans accord.
5. **Revue de régression** après tout sprint : rejouer le harnais complet, lister les écarts.
6. **Index des décisions** (tableau 2.2) tenu à jour à chaque renversement.
7. **Règle de nommage des scripts SQL** : une migration = un sujet ; le `THROW` suit le numéro.
8. **Règle de test des données** : `fictif.sql` régénéré et vérifié à chaque nouvelle contrainte.
9. **Règle d'accessibilité** : tout composant interactif nouveau a un nom accessible, un état et une interaction clavier.
10. **Règle de performance** : une page de liste ne charge jamais toute la table ; toute nouvelle requête de filtre est
    accompagnée de l'index nécessaire.
11. **Règle d'internationalisation différée** : tout texte neuf est en anglais dans un seul endroit de la couche
    concernée (pas de texte construit par concaténation lointaine) pour faciliter un futur catalogue.
12. **Règle des exemples de données** : jamais de données réelles (clients, comptes, montants) dans le dépôt, la
    documentation ou les captures.

---

## 19. Annexes

### 19.1 Modèle de question à l'utilisateur
Question complète et autonome (il peut ne voir que la boîte de dialogue) ; 2 à 4 options distinctes ; la
**recommandée en premier** avec « (Recommandé) » ; chaque option dit ce qu'elle change ; pas d'option « Autre » (elle
existe déjà). Exemple de sujet : « Comment afficher Allocated / Unallocated avec 5 devises non converties ? ».

### 19.2 Modèle de rapport de fin
```
<Une ligne : ce qui est livré, et « rien n'est commité ».>

**<Thème 1>**
- <changement>, <où> (lien relatif)
**<Thème 2>**
- …

**Vérifications** : <compilation, N repositories, N pages rendues, N tests de règle, résultats chiffrés>.
**Non vérifié** : <JavaScript dans un navigateur, SQL réel, …>.
**À faire de ton côté** : <migrations dans l'ordre, redémarrer l'application, tester …>.
**Décision pour toi** : <seulement s'il y en a une>.
```
Livrable destiné à d'autres personnes (document, message à envoyer) : la première ligne du message de remise nomme
l'audience (« Écrit pour : … »), elle n'est **pas** dans le fichier.

### 19.3 Définition de « terminé »
- [ ] Le comportement demandé est implémenté, **rien d'autre**.
- [ ] Contraintes propagées (5.6) ; règle recontrôlée côté service ; messages au format ; audit écrit.
- [ ] Aucun code mort (11.1) ; lignes ≤ 120 ; CRLF ; imports triés.
- [ ] Compilation de la copie OK ; `RepoCheck` OK ; `RenderAll` OK ; tests de règle concernés OK ; CSS inutilisé OK.
- [ ] `table.sql` + migration (+ `data.sql` / `fictif.sql` si besoin) cohérents.
- [ ] `SCENARIO.md`, `DOCUMENTATION.docx` (validé) et ce fichier à jour.
- [ ] Rapport honnête : limites de vérification, actions de l'utilisateur, décisions prises.
- [ ] **Rien n'est commité.**

### 19.4 Glossaire
**Allocated** : total des GP liées aux paiements (ayant un invoice amount). **Unallocated** : invoice amounts moins
Allocated. **Porteur** : paiement le plus ancien d'un groupe, qui porte tous les liens GP. **Groupe / paiements liés** :
paiements partageant un `id_link`. **Matching** : comparaison GP / invoice amount. **Mère** : ligne qui représente un
groupe dans la liste. **GP** : système interne de facturation. **WHT** : retenue à la source. **Harnais** : ensemble des
outils de vérification du scratchpad. **Scratchpad** : dossier temporaire de session pour les fichiers de travail.
**Flash** : message de page transmis après une redirection. **Combobox** : barre de recherche à suggestions.
