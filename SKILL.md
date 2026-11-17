---
name: dev-best-practices
description: Bonnes pratiques de développement logiciel réutilisables sur tous les projets, distillées de deux semaines de travail intense avec l'utilisateur sur une application Spring Boot / Thymeleaf / SQL Server. Couvre la méthode de travail avec l'utilisateur, la reprise d'un projet, le protocole de changement, la conception, la base de données (contraintes base → métier → affichage, migrations idempotentes), le back-end, le front-end et l'UX, les messages et erreurs, la qualité de code, la vérification sans environnement complet, la documentation, git, la sécurité et les pièges d'outillage Windows. À charger au début de toute tâche de développement, de revue ou de documentation et avant tout rapport de fin de tâche. Les règles propres à un projet (vocabulaire, modules, palette) sont dans son fichier de conventions (par ex. CONVENTION.md) qui l'emporte sur ce fichier.
---

# SKILL – Bonnes pratiques de développement (tous projets)

Ce fichier est **indépendant de tout projet**. Il contient ce qui a été appris, corrigé et demandé par l'utilisateur
pendant le développement d'une application de gestion (Spring Boot 4, Thymeleaf, Hibernate, SQL Server) et qui vaut
pour n'importe quel autre projet. Les exemples sont marqués **ex.** ; ils viennent de ce premier projet.

**Ordre de priorité quand deux sources se contredisent** : 1) la demande du message en cours ; 2) le fichier de
conventions du projet (`CONVENTION.md`, `CONVENTIONS.md`, `README`…) ; 3) ce SKILL ; 4) les réglages par défaut des outils.

Étiquettes :
- **[Règle]** : demandée explicitement par l'utilisateur ; vaut pour tous ses projets sauf contre-ordre.
- **[Pratique]** : habitude établie qui a bien fonctionné ; à suivre, à faire évoluer en le disant.
- **[À valider]** : idée de l'assistant, **pas encore décidée** (chapitre 18).

Table des matières : 0 Règles d'or · 1 Principes · 2 Collaboration · 3 Reprendre un projet · 4 Protocole de changement ·
5 Conception · 6 Base de données · 7 Back-end · 8 Front-end et UX · 9 Qualité de code · 10 Vérification et tests ·
11 Documentation · 12 Git et livraison · 13 Environnement et outillage · 14 Sécurité · 15 Pièges par technologie ·
16 Anti-patterns · 17 Modèles et annexes · 18 Propositions pour faire évoluer ce SKILL.

---

## 0. Les 40 règles d'or

**Collaboration**
1. **[Règle]** Répondre dans la **langue de l'utilisateur** (français). La langue du code, des commentaires et de
   l'interface est celle du projet (par défaut **anglais**).
2. **[Règle]** **Poser les questions avant de coder** quand c'est flou ou risqué : options distinctes, **la recommandée
   en premier**. Ne pas demander ce qui se lit dans le code. Une fois répondu, ne pas rouvrir la discussion.
3. **[Règle]** Faire **exactement** ce qui est demandé (« fais seulement ça »), avec **peu de fichiers** et des changements
   concis. Ce qu'on remarque en plus se **signale**, il ne se fait pas d'office.
4. **[Règle]** **Appliquer une remarque partout, dès la première fois.** L'utilisateur qui doit répéter une remarque
   (« j'ai déjà fait cette remarque ») a constaté un échec.
5. **[Pratique]** **La dernière instruction gagne.** Les décisions se renversent : mettre à jour les documents, ne pas
   garder l'ancienne règle.
6. **[Règle]** **Ne jamais toucher aux données, à la base ni à l'environnement de l'utilisateur.** On livre des scripts
   qu'il lance lui-même.
7. **[Règle]** **Ne jamais lancer un outil de build dans le dossier du projet** pendant que l'application tourne
   (rechargement automatique) : compiler et tester dans une **copie de travail**.
8. **[Règle]** **Commit et push uniquement sur demande.** L'utilisateur commite souvent en cours de session : relire
   `git status` avant d'éditer.
9. **[Pratique]** L'utilisateur **édite et reformate lui-même** les fichiers : relire avant d'éditer, retoucher le
   minimum, ne jamais écraser ses changements.
10. **[Règle]** Une permission refusée, un outil bloqué : **ne pas contourner**. Expliquer ce qu'on voulait faire et
    laisser décider.
11. **[Pratique]** **Vérifier avant d'annoncer « fait »**, et dire **explicitement ce qui n'a pas pu être vérifié**.
12. **[Pratique]** Les **constats hors périmètre** (document obsolète, fichier sensible versionné, incohérence) se
    signalent dans le rapport ; on ne les corrige pas sans accord.

**Conception**
13. **[Pratique]** Le **service est la source de vérité** : l'écran la reflète, ne la remplace jamais. Une règle visible
    à l'écran est recontrôlée côté serveur.
14. **[Règle]** Une valeur **dérivée se calcule**, elle ne se saisit pas ; elle est **recalculée à chaque changement**
    qui l'affecte, et son évolution est **historisée** (ex. le statut d'un paiement).
15. **[Règle]** Une contrainte se propage **base → entité → service → formulaire → affichage → import → données de test →
    documents**. Jamais une contrainte seulement à l'écran.
16. **[Règle]** **Avertir plutôt que muter** : pas de mise à jour en cascade ni de modification d'une clé sensible « en
    douce » ; on prévient l'utilisateur de ce qui va se passer.
17. **[Règle]** **NULL est vraiment NULL** : jamais `0` ni `""` pour une valeur absente.
18. **[Règle]** Une erreur prévisible n'est **jamais une page 500** : message actionnable « quoi : raison. que faire. ».
19. **[Pratique]** Aucun script ne détruit de données : **idempotent**, il **liste les lignes en conflit puis s'arrête**.
20. **[Pratique]** Filtres, tri lourd, pagination et agrégats **en base** ; pas de N+1 ; pas de « charger toute la table ».
21. **[Pratique]** Une condition ou une règle utilisée à plusieurs endroits est **écrite une fois**.
22. **[Règle]** Sécurité : autorisation à **deux niveaux** (route et service) ; aucun secret ni donnée réelle dans le dépôt.

**Qualité**
23. **[Règle]** **Aucun code inutile** : appels, affectations, `set`, constructeurs, données envoyées à la vue et non
    lues, imports, méthodes, champs, classes CSS.
24. **[Règle]** Refactoriser **seulement** les incohérences, redondances et écarts à la norme.
25. **[Règle]** Ne pas sur-généraliser : un fragment / une abstraction seulement pour ce qui doit rester identique.
    Répéter le même code **de façon cohérente** est acceptable.
26. **[Règle]** **Nommage cohérent** et **vocabulaire fixe** ; un renommage va jusqu'à toutes les couches décidées.
27. **[Pratique]** Un commentaire dit **pourquoi**, pas ce que fait la ligne.

**Interface**
28. **[Règle]** **CSS et JavaScript centralisés** (un fichier chacun) ; aucun style ni couleur dans les templates.
29. **[Règle]** **Symétrie, alignement, épure** : tout est aligné et symétrique ; moins de composants, mieux faits.
30. **[Règle]** Un composant a **la même apparence et le même comportement partout** (listes, filtres, formulaires,
    messages, boutons, statuts).
31. **[Règle]** **Mêmes mots pour les mêmes choses** : liens, boutons, titres, messages (jamais de variantes).
32. **[Règle]** Jamais une information portée par la **seule couleur** (icône + libellé).
33. **[Règle]** Formats uniformes : montants `1,234.56`, compteurs `1,234`, dates ISO sans heure inutile.
34. **[Règle]** Dataviz : **forme avant couleur**, table jumelle, clic sur une marque → liste déjà filtrée.

**Vérification, documents, livraison**
35. **[Pratique]** Un **harnais de vérification sans environnement complet** (compilation d'une copie, requêtes validées
    sans base, rendu de toutes les pages, tests de règles avec faux objets).
36. **[Pratique]** Les **documents sont mis à jour dans le même changement**.
37. **[Pratique]** Un livrable est écrit **pour son lecteur** ; le message de remise nomme l'audience.
38. **[Pratique]** Respecter les **fins de ligne** et la **largeur de ligne** du projet.
39. **[Pratique]** Des **données de test** réalistes, qui couvrent **tous les cas**, jamais réelles, reproductibles.
40. **[Règle]** Dire « je n'ai pas pu » ou « je ne sais pas » plutôt que simuler un résultat.

---

## 1. Principes

### 1.1 Une seule source de vérité pour chaque règle
La règle métier vit **dans le service** (ou le domaine). La base la renforce par des contraintes (dernier rempart), le
formulaire la rend facile à respecter (champs requis, longueurs, messages), l'affichage cache ce qui est interdit.
**Aucune de ces trois couches ne remplace la première.** Tester l'action interdite directement (requête forgée) doit
donner un refus propre, pas une erreur technique.

### 1.2 Calculer plutôt que saisir
Ce qui découle d'autres données (statut, total, solde, appartenance à un groupe) est **calculé** par une fonction unique,
appelée après **chaque** mutation concernée, et son changement est **historisé** (qui, quand, pourquoi, ancien et nouveau
statut). On ne propose jamais à l'utilisateur de le saisir. Si un recalcul est coûteux, le recalculer **à la lecture** plutôt
que de risquer une valeur périmée.

### 1.3 Défense en profondeur
Chaque contrainte vit à plusieurs niveaux : base (type, `NOT NULL`, `UNIQUE`, `CHECK`, clé étrangère), entité
(`nullable`, `length`), service (message précis), formulaire (`required`, `maxlength`, `min`, `step`), affichage
(« Optional », « None »), import, données de test. Une contrainte qui manque à un niveau finit en erreur technique.

### 1.4 Fail fast, fail clearly
Le contrôle se fait **au plus tôt** (début du service) et le message dit **quoi, pourquoi, que faire**. Une erreur
technique n'est jamais montrée à l'utilisateur ; elle est journalisée.

### 1.5 Avertir plutôt que muter
Quand un changement pourrait invalider d'autres données (un taux, un montant, une clé étrangère), on **n'applique pas**
de cascade silencieuse : on **informe** l'utilisateur des conséquences et on le laisse agir. Une clé étrangère qui
fige un fait historique n'est **jamais modifiée** après coup.

### 1.6 Réversibilité et non-destruction
Préférer **désactiver** (statut + historique) à supprimer (ex. un utilisateur ne se supprime pas). Une suppression
irréversible est **confirmée avec ses conséquences**. Les scripts de base sont idempotents et ne perdent aucune donnée.

### 1.7 Cohérence avant génie
Une solution banale, **appliquée partout de la même façon**, vaut mieux qu'une solution brillante appliquée à un
endroit. L'utilisateur remarque l'incohérence (alignement, vocabulaire, couleur) avant la sophistication.

### 1.8 Le moins de choses possible
Peu de fichiers, peu de composants, peu de couleurs, peu de colonnes, peu de KPI. Retirer est une fonctionnalité
(ex. le filtre min / max de montant a été retiré « pour l'alignement »). Pas de dépendance nouvelle sans accord.

### 1.9 Honnêteté de l'ingénierie
Dire ce qui est vérifié, ce qui ne l'est pas, ce qui a été supposé, ce qui peut casser. Reconnaître ses erreurs dans une
revue de régression. Ne jamais présenter une simulation comme un résultat.

---

## 2. Collaboration avec l'utilisateur

### 2.1 Reconnaître la manière de travailler
Travail **par sprints**, par petites tranches. Messages courts, rapides, avec des fautes de frappe : lire
l'**intention**. L'utilisateur contrôle **visuellement** chaque résultat et remarque les écarts d'alignement, de
vocabulaire, de comportement. Il utilise des MAJUSCULES pour insister (« ÉPURE », « VÉRIFIE… ») : c'est une consigne
forte, souvent déjà répétée.

### 2.2 Les questions
- **Avant d'implémenter** tout changement non trivial, surtout une règle métier : questions (1 à 4, options distinctes,
  recommandation en premier, chaque option dit ce qu'elle change). Les réponses « Autre » **remplacent** les options.
- **Après les réponses**, attendre le **« go »** si l'utilisateur l'a demandé (« pose-moi les questions, je dis go »).
- **Ne pas** poser de question dont la réponse est dans le code, le dépôt ou la conversation.
- Une question doit être **autonome** : l'utilisateur peut ne voir que la boîte de dialogue.
- Si deux options de l'utilisateur se contredisent (ex. un chiffre « complémentaire » mais mélangeant des devises),
  l'**écrire** dans le rapport et dans l'info-bulle de l'écran.

### 2.3 Phrases clés et réponse attendue
| L'utilisateur dit | L'assistant fait |
|---|---|
| « As-tu des questions ? » / « pose des questions » | poser les questions utiles, **ne pas coder** |
| « As-tu compris ? » | **reformuler** la règle, ses conséquences et ses cas limites, attendre |
| « Comprends-tu la gravité ? conseille le meilleur modèle » | exposer les options, les risques, recommander |
| « Go » | lancer ce qui a été décidé |
| « Fais seulement ça » / « juste le doc » / « change juste les tables » | périmètre **strict**, ne rien ajouter |
| « Regard de régression » / « juge l'accuracy et l'exactitude » | audit honnête, **y compris des erreurs de l'assistant**, avec corrections |
| « Code review et refactorise » | seulement incohérences, redondances, écarts à la norme |
| « Ça reste moche » | itérer sur le visuel sans défendre l'existant |
| « Je viens de merger / de discard… » | relire l'état réel du dépôt, repartir de **son** état |
| « Donne-moi le topo » | synthèse structurée, exhaustive si demandé |

### 2.4 Lire les indices de l'IDE
Les fichiers ouverts et les lignes sélectionnées donnent le **sujet** (il sélectionne une colonne puis parle d'unicité).
Ce n'est jamais une demande à lui seul.

### 2.5 Messages interrompus
« [Request interrupted] » : il renvoie ensuite la bonne version. Traiter la **dernière**, ne pas lancer d'actions lourdes
sur la précédente.

### 2.6 Symptômes rapportés
« Je ne vois pas le message », « ça ne fonctionne pas » : **diagnostiquer avant de corriger**. Causes d'environnement
d'abord : ressources non copiées par l'IDE, cache, session de rechargement automatique, port, mauvais profil. Un journal
collé se lit **du bas vers la cause racine** (`Caused by`).

### 2.7 Les renversements
Garder (dans le fichier de conventions du projet) un **tableau des renversements** : avant / maintenant / date. Une
fonctionnalité abandonnée (« sans retour ») n'est **pas ressuscitée** : repartir de l'état du code indiqué.

### 2.8 Rapport de fin
Court, dans la langue de l'utilisateur, sans emoji, **sans récapituler la conversation**. Ordre : 1) ce qui est livré,
par thème ; 2) **vérifications** (chiffres) ; 3) **ce qui n'a pas pu être vérifié** ; 4) **ce que l'utilisateur doit
faire** (scripts, redémarrage…) ; 5) **constats** hors périmètre ; 6) **décisions prises par défaut** ; 7) une
**question** seulement si une décision lui revient. Modèle au chapitre 17.2.

### 2.9 Pendant le travail
Phrases d'avancement très courtes. Quand une commande est longue, dire ce qu'on fait. Pas d'auto-félicitation, pas de
préambule, pas de long récit.

### 2.10 Remarques récurrentes
Tenir dans le fichier de conventions du projet un **registre des remarques** de l'utilisateur (« Open … partout »,
« pas de code en trop », « aligné et symétrique »…). Avant de livrer, **relire ce registre** et vérifier chaque point
sur le changement.

---

## 3. Reprendre ou démarrer un projet

### 3.1 Checklist de prise en main
1. Lire `README`, le fichier de conventions, la documentation, la mémoire de l'assistant.
2. `git status`, `git log`, branches : où en est-on, qui a modifié quoi, y a-t-il des changements non commités ?
3. Identifier la **pile** et ses versions (fichier de build), la **structure** (couches, modules), les **scripts de base**.
4. Identifier l'**environnement** : système, shell, outils présents / absents (Java, Python, node, Maven…), IDE,
   chemin avec espaces, fins de ligne.
5. Chercher les **harnais de vérification** existants et la **commande de compilation hors ligne**.
6. Lire un module complet de bout en bout (une liste, un formulaire, un service, un script) pour **calibrer** le style.
7. Lister les **écarts** observés (document obsolète, fichier sensible, nom divergent) : les signaler, ne pas les corriger.
8. Si aucun fichier de conventions n'existe : **proposer** d'en créer un (modèle au 17.5).

### 3.2 Modifier un code inconnu
Chercher **tous** les usages (`grep`) dans toutes les couches avant de modifier. Lire les commentaires de classe : ils
expliquent les règles. Comparer avec un fichier voisin pour imiter le style plutôt qu'en inventer un.

---

## 4. Protocole de changement

### 4.1 Les sept étapes
1. **Comprendre** (message, fichiers, état git).
2. **Chercher tous les usages** dans toutes les couches.
3. **Questions** si ambigu ; **reformuler** si « as-tu compris ? ».
4. **Écrire** les changements par **scripts à remplacements exacts** (4.2).
5. **Compiler** une copie ; **lancer les vérifications** adaptées (chapitre 10).
6. **Mettre à jour les documents** (chapitre 11).
7. **Rapporter** (2.8). Rien n'est commité.

### 4.2 Écrire les modifications
- **Script à remplacements exacts** : lit en `newline=''`, mémorise CRLF / LF, remplace sur du LF, **exige exactement une
  occurrence** de chaque ancre (sinon échec explicite), réécrit avec les fins de ligne d'origine. Squelette au 17.7.
- **Essai à blanc** sur une copie pour les gros changements (renommage, réécriture de messages), compilation de la
  copie, puis application.
- Après le script : **compter** les remplacements et **chercher les restes** de l'ancien texte.
- Les heredocs du shell cassent sur **apostrophes, antislashs et `\u`** : écrire le script dans un **fichier**.
- Un éditeur / outil d'écriture peut transformer des échappements (`﻿`) en vrais caractères invisibles ; contrôler
  `grep -P '[^\x00-\x7F]'` pour les fichiers qui doivent rester ASCII.
- Contrôler les **fins de ligne** après chaque série d'éditions ; couper les lignes à la largeur du projet ; trier les
  imports ; supprimer les imports devenus inutiles.

### 4.3 Découpage par sprint
Un sprint = une tranche. Quand l'utilisateur borne la tranche (« change juste les tables », « fais seulement le CRUD »),
**ne pas toucher** aux autres couches ni à la logique voisine. Livrer, laisser voir, puis recevoir la suite.

### 4.4 Checklists par type de changement
**Colonne ou contrainte de base** → 6.6 (cascade complète).

**Règle métier** :
- [ ] reformulée et confirmée ;
- [ ] écrite dans le **service** avec exception typée et message « quoi : raison. que faire. » ;
- [ ] valeurs dérivées recalculées et historisées ;
- [ ] audit écrit (succès **et** refus pertinent) ;
- [ ] écran : action cachée / désactivée **et** refus propre si elle est tentée ;
- [ ] test de règle + rendu des pages ; documents à jour.

**Écran** :
- [ ] gabarit existant copié ; fil d'Ariane, titre, actions, messages ;
- [ ] filtres en base + pagination serveur + chips ; tri ;
- [ ] vocabulaire du projet ; liens et boutons uniformes ;
- [ ] menu et sécurité de la route ; rendu dans le harnais.

**Message / exception** : canal du 8.7, format du 17.10, ajouté au catalogue du guide utilisateur.

**Renommage** : protocole 5.10. **KPI / graphique** : 8.10. **JavaScript** : 8.9 + test manuel 10.6.

### 4.5 Gros changements
Annoncer le **plan** (couches touchées, scripts à lancer, risques) avant d'exécuter ; si risqué, **demander**. Après un
gros changement : **revue de régression** (rejouer tout le harnais, relire les zones voisines, lister les écarts).

---

## 5. Conception et architecture

### 5.1 Couches et responsabilités
| Couche | Fait | Ne fait pas |
|---|---|---|
| Entité / modèle | mapping fidèle de la table, getters dérivés simples | logique métier |
| Repository / accès aux données | requêtes (filtres, agrégats, pagination) | règles |
| **Service** | **toutes** les règles et contrôles, transactions, recalculs, historique | rendu, HTTP |
| Contrôleur | lit les entrées, appelle un service, remplit le modèle, redirige, audite, appelle le canal de message | règles |
| DTO / vue-modèle | forme de ce que la vue affiche (calculé) ou du formulaire | accès aux données |
| Gabarits | affichage | décisions métier |

### 5.2 États, historique, audit
- Un objet qui change d'état a une **table d'historique** (qui, ancien / nouveau, note, date). Le dernier état = la
  dernière ligne, ou une colonne tenue par le même code.
- Un **journal d'audit** transversal enregistre les actions (créer, modifier, supprimer, valider, lier, importer,
  connexion) avec les valeurs **avant / après**. Prendre le **snapshot avant** l'enregistrement (l'entité chargée est
  modifiée sur place). Auditer aussi les **refus** importants. Écrire l'audit dans sa **propre transaction**.
- Les heures du journal sont stockées en **UTC** et affichées en heure locale.

### 5.3 Valeurs dérivées de plusieurs lignes
Calculer au niveau du **groupe** quand plusieurs enregistrements partagent un état (un groupe de paiements liés partage
son statut, son client, ses pièces). Un seul « porteur » porte les liens ; si le porteur sort, **transférer** les liens.

### 5.4 Suppression et désactivation
- Ne pas supprimer ce qui a une **histoire** (utilisateur, enregistrement référencé) : désactiver avec historique.
- Une suppression **refusée** quand elle casse une référence, avec un message qui dit qui la référence et que faire
  (jamais l'erreur d'intégrité brute) : attraper l'exception d'intégrité et la convertir.
- Les suppressions en cascade volontaires sont **annoncées dans la confirmation** (« Its history and attachments are
  deleted too »). Penser aux **fichiers** liés : ils ne disparaissent pas avec la ligne.

### 5.5 Unicité et concurrence
- L'unicité se garantit **en base** (index unique, **filtré** si la colonne est nullable) **et** se contrôle en service
  avec un message qui désigne le conflit (« already used by … », avec un lien).
- Comparer sans tenir compte de la **casse** quand l'utilisateur le suppose ; le dire dans le message.
- Envisager un **verrou optimiste** (version) pour les éditions concurrentes ; une séquence base pour les identifiants
  de groupe.

### 5.6 Paires et champs liés
Deux champs qui vont ensemble (montant + devise) sont **tous deux présents ou tous deux absents** : contrainte `CHECK`
en base, contrôle en service, message « go together: fill both or leave both empty ».

### 5.7 Argent, nombres, dates, texte
- **Montants** : décimal (`BigDecimal` / `DECIMAL(18,2)`), jamais flottant ; **nombre de chiffres et de décimales
  contrôlés** ; jamais de somme silencieuse de devises différentes (sinon : le dire à l'écran) ; règle d'arrondi écrite.
- **Négatif** refusé quand il n'a pas de sens.
- **Dates** : une date sans heure quand l'heure n'est pas utilisée (éviter les « bricolages » qui conservent l'heure
  cachée) ; fuseau explicite pour les horodatages d'audit ; formats de saisie ISO.
- **Texte** : une longueur maximale par colonne, contrôlée aussi dans le service et le formulaire ; Unicode (colonnes
  `NVARCHAR`) ; trim systématique ; vide → `NULL`.

### 5.8 Pagination, tri, recherche
- **Pagination côté serveur** partout (liste 10, sous-tableau 5). Une page hors limites est **ramenée** dans la plage.
- **Recherche = requête en base** déclenchée par un bouton **Filter** (et **Reset**), pas une recherche JS sur Entrée.
- Recherche « contient » : minuscules + échappement des jokers (`%`, `_`) ; le pattern vient d'une fonction commune.
- Tri par colonne : côté client pour la page affichée (rapide) ; côté serveur avec **liste blanche** si on veut toutes
  les lignes.
- Un groupe d'enregistrements affiché comme **une ligne** se pagine par **clé de ligne** (groupe ou individu).

### 5.9 Import de fichiers
- Formats reconnus par l'**en-tête**, pas par l'extension seule ; chaque format documenté (colonnes, requis, destination).
- **Aperçu avant import** montrant les lignes **du fichier** (pas le résultat) ; deux boutons d'import (haut et à côté de
  l'aperçu) ; bouton inactif tant qu'aucun fichier n'est choisi.
- Une ligne invalide **arrête tout** et n'enregistre rien ; le message donne la **position** et la raison.
- Valeurs vides → `NULL` ; montants tolérants (`1250.50`, `1,250.50`, `1.250,50`) mais **négatifs refusés** ; la
  contrainte d'un champ requis s'applique à l'import.
- L'import est **audité** et crée l'historique initial (statut de départ).

### 5.10 Protocole de renommage **[Règle]**
1) demander la **liste exacte** des noms ; 2) fixer le **périmètre** (côté client seulement : messages, HTML, JS ; ou
jusqu'au métier et à la base : entités, repositories, méthodes, URLs, tables, colonnes, contraintes, scripts, harnais,
documents) ; 3) savoir ce qui est **gardé** ; 4) décider migration ou schéma complet seulement ; 5) attendre le « go » ;
6) chercher l'ancien nom dans **tout** (commentaires, messages, noms de méthodes `set…`, tests, documents) jusqu'à zéro
résultat ; 7) compiler, valider les requêtes, comparer entités ↔ schéma, rendre toutes les pages. **Messages et noms de
méthodes compris.**

### 5.11 Configuration
Aucun secret ni chemin absolu dans le code. Un fichier de configuration réel **ignoré par git** doit avoir un
**fichier d'exemple** versionné. Des profils (dev / prod) pour le cache, les cookies sécurisés, les chemins.

### 5.12 Extensibilité
Préparer l'évolution sans la coder : isoler une règle changeante derrière **une fonction** (ex. la comparaison des
montants prête à recevoir une conversion de devise), documenter dans le fichier de scénarios les **questions ouvertes**
du prochain sprint.

---

## 6. Base de données

### 6.1 Nommage
| Élément | Convention |
|---|---|
| Table | `snake_case`, **singulier** |
| Clé primaire | `id_<table>` |
| Clé étrangère (colonne) | `<référence>_id` |
| Référentiel de statuts | `<x>_status(code, value)`, `code` = clé métier en MAJUSCULES, jamais traduite |
| Historique | `<x>_history` |
| Dates | `date_add` (ajout, défaut serveur), `date_<fait>` pour les dates métier |
| Montants | `<x>_amount` en `DECIMAL(18,2)` |
| Contraintes | `PK_`, `FK_`, `UQ_` (contrainte unique), `UX_` (index unique), `IX_` (index), `CK_`, `DF_` + table (+ colonne) |
| Séquence | `seq_<nom>` |
| Migration | `NNN-migration_<description_snake>.sql`, numéro **suivant** (jamais de doublon) |

### 6.2 Contraintes à utiliser
`NOT NULL` pour ce qui est toujours là ; `UNIQUE` (index **filtré** `WHERE col IS NOT NULL` pour une colonne nullable) ;
`CHECK` pour les paires et les bornes (`>= 0`) ; clés étrangères nommées ; valeurs par défaut nommées.

### 6.3 Scripts de migration
- En-tête qui dit **ce que fait** le script et « **Safe to run more than once** ».
- **Idempotent** : tester l'existence de la table / colonne / index avant de créer.
- **Conflit de données** (passage à `NOT NULL`, à `UNIQUE`) : `SELECT` des lignes fautives puis `THROW` **sans rien
  modifier** ; ne jamais inventer de valeurs. Code d'erreur dérivé du numéro de migration.
- Un `ALTER COLUMN` est bloqué par un **index dépendant** : le supprimer puis le recréer.
- Une **séquence** demande une permission explicite au compte applicatif ; le compte applicatif ne fait **que** lire et
  écrire les tables.
- Chaque migration est **reportée dans le schéma complet** (`table.sql`) et, si c'est un référentiel, dans le fichier de
  données. Les deux dossiers (`migrations/`, `staging/`) évoluent **ensemble**.
- Squelette au 17.8.

### 6.4 Scripts de création (staging)
`init` (base, login, utilisateur applicatif, droits minimaux), `table` (schéma complet idempotent), `data` (référentiels
seulement : statuts, rôles, pays, devises, comptes de départ ; **pas** de données de test), `fictif` (jeu de test, 6.5),
`reset` (vide les enregistrements métier et leurs dépendances, dans l'ordre des clés étrangères).

### 6.5 Données de test
- **Générées** par un script à **graine fixe** (même résultat à chaque génération), **marquées** pour pouvoir les purger
  (préfixes d'identifiants, première note d'historique), avec un bloc de **purge** commenté.
- Elles couvrent **tous les cas** : valeurs absentes, chaque statut, groupes, devises variées, montants avec retenue,
  référentiels non liés.
- Elles **respectent toutes les contraintes** et rejouent les **règles de l'application** (le statut final de chaque
  enregistrement est recalculé par un contrôle indépendant).
- Elles sont **réalistes mais fictives** : jamais de données réelles (clients, comptes, montants). Une répartition
  **homogène par mois** (ex. 6 à 25 enregistrements par mois sur 24 mois) rend les graphiques utiles.
- Chronologie cohérente : un historique suit l'ordre réel des événements (création, liens, validations) et ne dépasse
  jamais « maintenant ».

### 6.6 Cascade d'une contrainte (base → métier → affichage) **[Règle]**
| Couche | À faire |
|---|---|
| Migration | script idempotent qui liste les conflits et s'arrête |
| Schéma complet | à jour |
| Entité | `nullable`, `length`, `unique` |
| Service | contrôle + message |
| Formulaire | `required`, `maxlength`, `min`, `step` ; repère `*` ou « Optional » |
| Affichage | « None » / « Not provided » **seulement** pour ce qui est nullable |
| Import | une ligne qui viole la contrainte arrête l'import avec sa position |
| Données de test | respectent la contrainte |
| Harnais | comparaison entités ↔ schéma, tests de règle |
| Documents | champ requis, messages |
Dans l'autre sens, un champ rendu **facultatif** l'est à l'écran **et** dans le service, et reste requis là où la règle
le veut (création).

### 6.7 Performance de la base
Index sur toute colonne de **filtre / jointure / période** ; un index par migration. Agrégats en base. Éviter les
sous-requêtes corrélées sur de gros volumes (dénormaliser un « état courant » si besoin). Contrôler les plans avant de
promettre.

### 6.8 SQL Server (cette pile)
`USE [db]; GO` ; `SET NOCOUNT ON` ; les `DECLARE` ne passent pas d'un lot `GO` à l'autre ; `THROW` pour arrêter ; `DATETIME2(0)` ;
`NVARCHAR` ; `IDENTITY(1,1)` ; séquence : `NEXT VALUE FOR` exige `UPDATE` sur la séquence ; port **1433** par défaut
(1434 = connexion administrateur dédiée / navigateur) ; un compte applicatif = login serveur + utilisateur de base +
droits lecture / écriture.

---

## 7. Back-end (référence : Java / Spring, transposable)

### 7.1 Structure
Packages par rôle : `config`, `controller`, `dto`, `entity`, `exception`, `repository`, `security`, `service`.
Injection par constructeur (Lombok `@RequiredArgsConstructor`). Une classe par fichier. Services `@Transactional`
(`readOnly` pour les lectures).

### 7.2 Entités
`@Table` / `@Column(name = …, nullable, length)` fidèles à la base ; clés étrangères nommées (`@ForeignKey`) ;
`@CreationTimestamp` pour `date_add` ; getters dérivés simples ; **le schéma est validé** au démarrage (`ddl-auto=validate`),
donc toute divergence entité ↔ table échoue : comparer systématiquement.

### 7.3 Requêtes
- **Constantes partagées** pour les conditions réutilisées (statut courant, filtre de recherche, clé de ligne, période).
- **Projections d'interface** pour les agrégats ; jamais `findAll()` puis calcul en mémoire pour un tableau de bord.
- **Lots** : `IN (:ids)` au lieu d'une requête par ligne ; `@EntityGraph` / `join fetch` pour ce que la page affiche ;
  relation **nullable** → **`left join fetch`**.
- Paramètres facultatifs `(:p is null or …)` ; liste `IN` vide invalide → drapeau + id factice.
- Suppressions en masse : `@Modifying(flushAutomatically = true)` + `delete … in`.
- Nom dérivé : le `_` est un séparateur de chemin ; `@Query` explicite si le champ contient `_`.
- **Valider sans base** chaque requête nouvelle (outil de 10.2).

### 7.4 Services
Ordre des contrôles : **requis → format / longueur / chiffres → existence des références choisies → unicité → état
métier**. Contrôles partagés écrits une fois (`checkLength`, `checkDigits`, `checkNotNegative`). Après toute mutation :
**recalcul + historique**. Exceptions **typées** (7.6). Vide → `null`.

### 7.5 Contrôleurs
```java
try {
    Entity saved = service.save(form, userId);                       // règles dans le service
    audit.record("CREATE", "Entity", saved.getId(), "Entity created", before, snapshot, "SUCCESS", null);
    Flash.success(redirectAttributes, "Entity X created.");
    return "redirect:/…";                                             // POST-redirect-GET
} catch (FieldException e) {                                          // le refus concerne un champ
    result.rejectValue(e.getField(), "invalid", e.getMessage()); return form(model);
} catch (BusinessException e) {                                       // refus ou échec à expliquer
    Flash.error(model, e.getMessage()); return "…/form";
}
```
- Création → liste ; modification d'un objet à page de détail → **cette page** ; suppression → liste ; actions qui
  modifient en **POST** (CSRF) ; jamais en GET.
- Filtres : paramètres facultatifs à types forts ; une méthode `listUrl(...)` reconstruit l'URL avec les filtres actifs ;
  `pageBase` pour la pagination ; liste de **chips** (libellé + URL sans ce filtre).
- Un attribut du modèle que le template ne lit pas est du code mort.

### 7.6 Exceptions **[Règle]**
| Type | Quand | Effet |
|---|---|---|
| `BusinessException` | refus / échec que l'utilisateur peut corriger | message affiché tel quel |
| `FieldException(champ, message)` | le refus concerne **un champ** | texte sous le champ |
| `NotFoundException(sujet)` | l'enregistrement n'existe pas | page 404 avec la raison, ou message de page |
| sous-classe spécifique | cas avec lien ou donnée supplémentaire (ex. conflit avec lien « Open … ») | message + lien |
| toute autre | **bug** | page 500 générique ; détails dans les journaux |
Un contrôleur ne choisit **jamais** un champ ni un comportement en lisant le **texte** d'une exception. Ne pas lever
d'exceptions génériques de la bibliothèque pour un message destiné à l'utilisateur. Un gestionnaire global transforme les
exceptions non attrapées en pages d'erreur qui donnent la raison.

### 7.7 Validation
Une seule approche par projet : **le service décide**. Des annotations de validation (Bean Validation) ne sont tolérées
que si elles sont étendues partout, sinon deux logiques coexistent.

### 7.8 Journalisation
Journaux techniques (niveau, jamais de données sensibles ni de mot de passe) ≠ **audit** métier (7.9). Un identifiant de
corrélation relie une page 500 à son journal.

### 7.9 Audit
Actions normalisées (`CREATE`, `UPDATE`, `DELETE`, `VALIDATE`, `LINK`, `UNLINK`, `IMPORT`, `VIEW`, `LOGIN_SUCCESS`,
`LOGIN_FAILURE`, `LOGOUT`) ; module = nom de l'entité ; description courte en anglais ; statut `SUCCESS` / `FAILURE`.
Toute action qui modifie des données est auditée.

### 7.10 Fichiers joints
Nom de stockage **aléatoire** (UUID), chemin vérifié (pas de sortie du dossier), taille limitée avec une page d'erreur
dédiée, types acceptés, nettoyage des fichiers orphelins (voir 5.4).

---

## 8. Front-end et UX

### 8.1 Principes
Sobre, **aligné, symétrique**, épuré. Peu de couleurs, tirées d'**une palette fixée par l'utilisateur**. Ne pas colorier
le **texte** d'un statut ou d'un montant. Un composant nouveau est d'abord comparé à l'existant. Les textes sont
**génériques et alignés** d'une page à l'autre ; pas de phrases verbeuses.

### 8.2 CSS
- **Un seul fichier** chargé par l'en-tête commun ; **aucun** `<style>` ni couleur en dur dans un template.
- Ordre : **tokens** (`:root`) → base → navigation → page → boutons → cartes et badges → filtres → tableaux →
  formulaires → pages → responsive. Un composant se range dans sa section.
- **Toute couleur vient d'un token**. Dimensions communes en variables (rayon, hauteur de champ, largeur de bouton d'action).
- Aucune déclaration dupliquée, aucune **classe sans usage** (contrôle automatique).
- États par attributs (`data-status="…"`) plutôt que par des classes éparpillées ; `:has()` accepté pour les états
  cochés (navigateurs récents).
- Adaptations à 992 / 768 / 576 px ; marges latérales de 14 à 20 px.

### 8.3 Gabarits
Un en-tête commun appelé **une fois** (CSS, JS) et une barre de navigation séparée. Fragments **seulement** pour ce qui
doit rester identique (messages, résumé de filtres, pagination, bloc de matching, pages d'erreur). Sinon répéter, mais
de façon cohérente.

### 8.4 Listes
Fil d'Ariane → en-tête (titre « <Entité> list », phrase courte, actions « New … » / « Import ») → messages → carte :
barre d'outils (titre + compteur) → **filtres sur une ligne** → résumé (N résultats, chips, « Clear all ») → tableau →
pagination.
- Colonnes **alignées** : nombres à droite, chiffres tabulaires, devise en badge juste après.
- Cellules sur **une ligne** (pas de retour à la ligne qui élargit) ; la carte défile horizontalement ; texte long
  **tronqué avec « … » et info-bulle**.
- **Survol de la ligne entière** (colonne Actions comprise) ; ligne cliquable = survol teinté + barre d'accent ;
  la sélection qui se re-clique ne doit pas perdre le détail.
- Boutons d'action **de même largeur**.
- Tri par colonne (clic = croissant puis décroissant, une colonne à la fois, vides en dernier).
- État vide : « No X yet » / « No X match your filters ».
- Ne pas afficher d'**identifiants techniques**.

### 8.5 Filtres **[Règle]**
Une ligne si possible, sinon deux lignes en **grille** où ce qui est « sous » une colonne est exactement sous elle. Boutons
**Filter / Reset**. Chips retirables. Filtres **conservés** d'une page à l'autre. Sélection multiple par **boîte de
recherche** + liste ; un clic sur une option **bascule** (désélection possible). Un filtre à deux états est une **pastille
à bascule**. Pas de filtre superflu. Dates : « from » sous la première colonne, « to » sous la deuxième.

### 8.6 Formulaires **[Règle]**
Compacts, fluides, dans l'**ordre de la liste**. Champs obligatoires `*`, facultatifs « Optional ». Montant + devise **sur
une ligne**. Valeurs par défaut utiles (date du jour, devise principale en premier). Placeholders cohérents et
explicites. Zone de note **sur une seule ligne**. Formulaire refusé = **réaffiché avec la saisie** et la raison.
Choisir **un** enregistrement par une **barre de recherche à suggestions** qui **affiche le choix dans la barre** ; un
filtre utilise la sélection multiple.

### 8.7 Messages, confirmations, popups **[Règle]**
| Situation | Canal |
|---|---|
| Action irréversible (supprimer, valider, désactiver, délier) | **popup de confirmation** avant, avec la **conséquence** |
| Saisie ou contrôle sans quitter la page | **popup formulaire** (`<dialog>`), erreurs **dans** la popup |
| Résultat d'une action | **message de page** après redirection |
| Formulaire refusé en bloc | message **au-dessus des champs**, formulaire réaffiché |
| Refus lié à un champ | texte **sous le champ** |
| État d'un enregistrement à surveiller | **bandeau** (avertissement / info) |
| Page impossible | **page d'erreur** avec la raison |
Jamais `alert()` ni `confirm()` du navigateur. Une seule popup de confirmation générée par le JS commun (libellé et icône
repris du bouton cliqué, bouton **rouge** pour une suppression, **Annuler** sélectionné par défaut).
Couleurs de message : succès (vert), info (bleu de la palette), avertissement (jaune), erreur (rouge) ; la couleur est
sur la bordure, une teinte et l'**icône** (ajoutée par le CSS), le texte reste en encre.

### 8.8 Microcopy
- Titres « <Entité> list », « New <entité> », « Edit <entité> ».
- Liens vers une liste : **« Open … »** toujours.
- Boutons : New, Edit, Delete, Save, Cancel, Filter, Reset, Import, Preview, Validate, Activate / Deactivate, View table /
  View chart. **Pas de synonymes.**
- Statuts en **MAJUSCULES** avec couleur + icône.
- Placeholders et aides expliquent la **sémantique** du champ (ex. « Name or bank account number, as given by the bank »).
- Absence : « None » (montant), « Not provided » (référence manquante). Pays, rôle : texte simple (jamais en badge).
- Formats : `1,234,567.89` avec devise, `1,234`, `yyyy-MM-dd`. Fixer la locale des formatages JS (`en-US`) pour que le
  navigateur de l'utilisateur ne change pas le séparateur.
- Un **vocabulaire** (glossaire des libellés) est tenu dans le fichier de conventions ; avant de livrer, **extraire
  tous les libellés de boutons / liens** et comparer.

### 8.9 JavaScript **[Pratique]**
- Un **fichier**, un **bloc par fonctionnalité** dans une IIFE précédée d'un commentaire (attribut déclencheur,
  comportement, cas limites). Branchement par attributs **`data-*`** ; pas de `onclick` en ligne.
- Pas de framework sauf décision ; les popups natives `<dialog>`.
- Toute erreur réseau / serveur → **phrase complète** à l'utilisateur ; `sessionStorage` dans un `try/catch` ; un `fetch`
  POST porte le **jeton CSRF** (celui du formulaire).
- Accessibilité : rôles, `aria-expanded`, `aria-sort`, focus visible, **clavier** (flèches, Entrée, Espace, Échap),
  `prefers-reduced-motion`.
- Non ASCII en échappements `\uXXXX` ; accolades / parenthèses équilibrées (contrôle automatique si pas d'interpréteur).
- Sans la bibliothèque externe (CDN bloqué), l'alternative **tableau** reste utilisable.
- **Tout JavaScript non exécuté ici est signalé** et accompagné d'une liste de test manuel (10.6).

### 8.10 Dashboard et dataviz **[Règle]**
- **Toujours filtré par période**, **par défaut le mois en cours**, avec raccourcis (This month, Last month, Last 3 months,
  This year) et dates libres.
- **Peu d'éléments, sans redondance** (ex. 8 KPI + 3 graphiques). Retirer vaut mieux que surcharger.
- **KPI** = libellé, valeur (chiffres proportionnels), légende, lien « Open … » vers la liste correspondante ;
  icône `ⓘ` avec explication au survol et au clavier quand la définition n'est pas évidente.
- **Graphiques** : forme choisie selon la question (comparaison → barres, évolution → colonnes / lignes, parts → camembert
  si demandé, avec légende) ; barres fines ; grille discrète ; **une couleur** sauf pour les statuts ; valeurs à zéro
  affichées ; info-bulle nombre + part.
- **Table jumelle** pour chaque graphique (« View table » / « View chart »).
- **Un clic sur une marque (barre, part) ou une ligne ouvre la liste déjà filtrée.**
- Ne jamais additionner des devises différentes sans le dire (info-bulle) ; totaux par devise sinon.
- Valider la palette (contraste, séparation) ; le jaune n'a pas assez de contraste seul → icône + libellé.
- La demande explicite de l'utilisateur l'emporte sur la règle par défaut (camembert).
- Un bouton vers le rapport externe (Power BI) quand il existe.

### 8.11 Accessibilité et responsive
Libellés liés aux champs, texte jamais seul en couleur, focus visible, contrastes, cibles de clic suffisantes, grilles
qui s'empilent sous 576 px, tableaux qui défilent dans leur carte, ordre de tabulation logique.

### 8.12 Performance du front
Peu de requêtes ; bibliothèques externes en nombre limité, avec version exacte ; auto-hébergement ou `integrity` à envisager.

---

## 9. Qualité de code

### 9.1 Code inutile **[Règle]**
À chercher à **chaque** changement : méthodes, champs privés, constantes, classes, imports, variables ; **appels**,
**affectations**, **`set`**, **constructeurs** inutiles ; attributs de modèle jamais lus ; données envoyées à la vue et non
utilisées ; paramètres inutilisés ; classes CSS sans usage ; déclarations CSS dupliquées ; code commenté ; `TODO` oubliés.
Un script les détecte (méthodes sans référence, attributs de modèle non lus, imports inutiles, champs privés jamais
utilisés, constantes) ; connaître ses **faux positifs** (classes construites dynamiquement, getters générés, méthodes
appelées par le framework).

### 9.2 Refactoriser **[Règle]**
Seulement ce qui présente des **incohérences, redondances ou écarts à la norme**. Un changement à la fois, comportement
inchangé, vérifié. Pas de réorganisation massive, pas de création de fichiers « par principe ».

### 9.3 Style
Indentation et largeur du projet (ici 4 espaces, 120 colonnes), accolades toujours, noms qui disent l'intention,
méthodes courtes, imports triés, constantes nommées, `final` pour les champs de DTO. Un commentaire (Javadoc courte)
sur toute classe, méthode ou constante non triviale : il explique le **pourquoi** et les cas limites.

### 9.4 Valeurs absentes
`null` partout (base, entité, DTO, import, affichage). Pas de sentinelle (`0`, `""`, `-1`).

### 9.5 Revue de régression
Après un sprint : rejouer tout le harnais, relire les zones voisines des changements, comparer les messages et libellés
entre écrans, lister ce qui a divergé, corriger, **reconnaître ses propres erreurs**.

---

## 10. Vérification et tests

### 10.1 Principe
Quand l'environnement complet (base, navigateur, serveur) n'est pas disponible, on construit un **harnais** léger dans
un dossier de travail. S'il est volatil, le **versionner** (chapitre 18). Toute livraison est vérifiée par au moins :
**compilation**, **validation des requêtes**, **rendu de toutes les pages**, et les **tests de règles** concernés.

### 10.2 Outils du harnais
| Outil | Rôle |
|---|---|
| Copie du projet compilée hors ligne | détecte les erreurs de compilation sans toucher au projet vivant |
| Rendu de **toutes** les vues avec données factices et dialecte de sécurité | trouve les erreurs d'expression et de fragment |
| Fabrique de repositories **sans base** | valide les noms dérivés et compile chaque requête |
| Comparaison **entités ↔ schéma** | indispensable avec la validation de schéma au démarrage |
| Tests de règles avec **faux repositories** (proxies dynamiques) | vérifient les statuts, la liaison, les contraintes, l'import |
| Détecteur de code mort | 9.1 |
| Boucle « CSS inutilisé » | pour chaque classe du CSS, rechercher dans templates et JS |
| Contrôle d'équilibrage du JS | accolades, parenthèses, crochets |
| Validateurs de documents | schéma XSD d'un `.docx` |
| Contrôle indépendant des données de test | recalcule chaque état final et le compare à l'historique généré |

### 10.3 Que lancer selon le changement
| Changement | Minimum |
|---|---|
| Gabarit / CSS | compilation, rendu des pages, CSS inutilisé, lecture du HTML rendu |
| JavaScript | équilibrage + **test manuel** |
| Requête / repository | compilation, validation des requêtes |
| Entité / colonne | compilation, validation des requêtes, comparaison schéma, scripts SQL relus |
| Règle de service | test de règle (ajouter les cas), compilation |
| Import | tests d'import (ajouter les cas d'erreur) |
| Dashboard | requêtes, rendu **plein et vide** |
| Message | rendu et recherche des anciens libellés |
| Données de test | contrôle indépendant |

### 10.4 Écrire de bons tests de règle
Un cas **par branche de la règle** (passant, refusé, limite) ; le message attendu est vérifié ; un cas de **non-régression**
pour chaque bug corrigé ; les faux objets reproduisent les **sémantiques de la base** (casse, unicité) ; nommer le test
par la règle (« two clients → refused »).

### 10.5 Ce qui n'est pas vérifiable (à dire)
JavaScript exécuté, scripts contre une vraie base, requêtes sur de vraies données, connexion réelle, rendu visuel exact
(alignements, couleurs), impression / Word. Le **dire dans le rapport** et donner les contrôles manuels.

### 10.6 Liste de test manuel (modèle)
1) connexion (cas OK, compte inactif, mauvais mot de passe) ; 2) tableau de bord (période, clic sur marque, bascule
table / graphique, info-bulles) ; 3) liste (filtres, chips, pagination avec filtres conservés, tri, clic ligne, survol,
modes spéciaux) ; 4) détail (actions, popups, validations, historique) ; 5) popups de confirmation (texte, bouton rouge,
Annuler par défaut, Échap) ; 6) import (fichier, aperçu, boutons, erreurs) ; 7) formulaires (requis / facultatifs,
refus sous le champ, saisie conservée) ; 8) pages réservées (autre rôle) ; 9) écrans étroits.

### 10.7 Intégration continue **[À valider]**
Compilation + tests + contrôle de style à chaque pull request.

---

## 11. Documentation

### 11.1 Le jeu de documents
| Document | Langue | Lecteur | Contenu |
|---|---|---|---|
| `README` | langue du projet | développeur | installation (ordre des scripts), lancement, structure, liens |
| Conventions du projet (`CONVENTION.md`) | langue de l'équipe | assistant et équipe | règles propres au projet, vocabulaire, pièges, registre des remarques |
| Scénario métier (`SCENARIO.md`) | langue de l'utilisateur | utilisateur et assistant | logique métier actuelle, ce qui n'est pas encore appliqué, questions du prochain sprint |
| Guide utilisateur (`DOCUMENTATION.docx`) | langue des utilisateurs finaux | utilisateurs | utilisation **par utilisateur puis par fonctionnalité**, chaque scénario, captures |
| Ce SKILL | langue de l'utilisateur | assistant | pratiques générales |

### 11.2 Règles **[Pratique]**
- Les documents sont mis à jour **dans le même changement** que le code.
- **Petites retouches ciblées** quand l'utilisateur reformate un document ; ne pas le réécrire.
- Un document **obsolète** est supprimé ou remplacé par un renvoi (ne jamais laisser deux vérités).
- Dates **absolues** dans les documents.
- Un **tableau des renversements** et un **index des décisions** dans le fichier de conventions.

### 11.3 Guide utilisateur
- Plan : introduction (termes, statuts, messages, limites connues), démarrage, guide **par utilisateur**, **par
  fonctionnalité**, référence des messages, annexe des limites.
- Chaque scénario : **étapes numérotées** et tableau **situation → message affiché → que faire**.
- Un **emplacement de capture** par écran important : cadre numéroté, légendé (« Figure n – … »), remplaçable.
- Les **libellés de boutons sont exactement ceux de l'écran** (extraits des gabarits et comparés).
- Mentionner les limites connues (ex. « les devises ne sont pas encore converties »).

### 11.4 Générer un `.docx` depuis un modèle
Partir du **modèle Word de l'équipe** (styles, en-tête, pied, sommaire). Le contenu est une liste de blocs (titres,
paragraphes, listes, tableaux, captures, encadrés) assemblée en XML par un script. Après génération : **valider** le
document (XSD), vérifier les styles de tableau et de légende, laisser Word **mettre à jour les champs** à l'ouverture.
Ne pas piloter Word par automatisation (blocage sur une question, processus caché). Le rendu visuel n'est pas vérifiable
sans Word / LibreOffice : le dire.

### 11.5 Mémoire de l'assistant
Mémoriser les **faits non évidents** (préférences, décisions, emplacements) et non ce que le dépôt contient déjà. Mettre
à jour plutôt que dupliquer.

---

## 12. Git et livraison

- **[Règle]** Ne **pas** commiter ni pousser sans demande ; ne pas indexer ; aucune opération destructrice.
- Avant d'éditer : `git status`, `git log`. Une fusion de l'utilisateur peut apporter le travail d'un collègue
  (audit, import) : **ne pas le casser**, réappliquer notre travail autour ; en cas de fusion de branche, **tout prendre
  en gardant notre nommage**.
- Messages de commit : **anglais**, ligne d'objet à l'impératif (« Add period analytics and payment filters »),
  paragraphe d'explication, ligne d'attribution du contexte ; pull request avec la ligne « Generated with Claude Code ».
- Branches : une branche par fonctionnalité fusionnée par pull request dans la branche de développement.
- `.gitignore` : cibles de build, dossiers d'envoi, configuration réelle (secrets) ; vérifier qu'aucun **fichier sensible**
  (relevés réels, clés) n'est versionné.
- Fins de ligne : respecter `.gitattributes` / `autocrlf` ; les fichiers du projet conservent leur convention.
- Les fichiers binaires volumineux (rapports) sont signalés.

---

## 13. Environnement et outillage

| Sujet | Règle / piège |
|---|---|
| Système | Windows ; Git Bash **et** PowerShell ; le répertoire courant est réinitialisé entre les appels ; chemins avec **espaces** (OneDrive) : toujours entre guillemets ; noms courts `USER~1` ; `cygpath -w` pour passer un chemin à un programme Windows |
| Java | utiliser `$JAVA_HOME/bin/java` ; le `java` du PATH peut être une vieille version |
| Maven | hors ligne (`-o`), **dans la copie de travail** ; `dependency:build-classpath` indisponible hors ligne → construire le classpath à la main |
| Interpréteurs | Python 3 disponible ; node, pandoc, LibreOffice, pdftoppm souvent **absents** → ne pas promettre ce qui exige ces outils |
| IDE | peut ne pas copier les ressources vers le dossier de classes : un gabarit « introuvable » ou périmé vient souvent de là |
| Rechargement automatique | un redémarrage pendant une compilation peut laisser un bean introuvable → redémarrage propre |
| Écriture de fichiers | heredoc cassé par apostrophes / antislashs / `\u` → écrire le script dans un fichier ; `sed -i` et certains éditeurs changent les fins de ligne |
| Suppression | peut être bloquée : **déplacer** vers le dossier de travail ; ne jamais écrire les sorties de test dans `src/` |
| Permissions | un refus : ne pas contourner |
| Fichiers verrouillés | un fichier ouvert dans Word refuse l'accès : travailler sur une copie |
| Processus | ne jamais arrêter un processus de l'utilisateur ; si on en a lancé un par erreur, le signaler |

---

## 14. Sécurité (check-list)

- Autorisation à **deux niveaux** : route **et** service ; l'affichage conditionnel n'est qu'un confort.
- Secrets hors dépôt ; **fichier d'exemple** de configuration ; aucune donnée réelle (clients, comptes, relevés) dans le
  dépôt, les données de test ou la documentation.
- **CSRF** actif ; actions qui modifient en POST ; les requêtes JS portent le jeton.
- Mots de passe : hachage adapté (BCrypt), longueur bornée, saisis deux fois, jamais journalisés.
- Compte inactif / identifiants invalides : messages choisis en connaissance du risque d'**énumération de comptes**
  (message dédié accepté pour une application interne, à signaler).
- **Ressources publiques** : tout ce que la page de connexion charge (logo, CSS, JS) doit être autorisé, sinon la
  redirection après connexion part vers cette ressource.
- Fichiers joints : nom aléatoire, chemin contenu, taille et types limités.
- Pas d'**information technique** dans les messages utilisateur.
- Bibliothèques externes : version exacte ; `integrity` / auto-hébergement / CSP à envisager.
- Verrouillage ou limitation des tentatives de connexion à envisager.
- Rôles : fonctions d'administration (gestion des utilisateurs, audit, validation) **réservées** côté route **et**
  service ; on ne change **jamais son propre rôle ni son propre statut**.

---

## 15. Pièges par technologie

### 15.1 Thymeleaf
- `th:replace` passe **avant** `th:if` → envelopper dans `th:block`.
- `param` est réservé → renommer le paramètre de fragment.
- Mode restreint : `th:data-*` contenant certains mots est refusé → `th:attr`.
- `th:attr` **supprime** un attribut à valeur vide → valeur sentinelle.
- `@{${expr}}` pour une URL calculée ; `th:field` fonctionne sur un `<input type="hidden">`.
- Toujours **rendre toutes les pages** : une erreur dans un fragment utilisé partout n'apparaît pas autrement.
- `#numbers.formatDecimal(x, 1, 'COMMA', 2, 'POINT')` ; `#temporals.format(date, 'yyyy-MM-dd')`.

### 15.2 Spring / JPA / Hibernate
- Validation de schéma : toute différence échoue au démarrage.
- `_` dans un nom dérivé = séparateur de chemin → `@Query`.
- `join fetch` interne sur une relation nullable **masque des lignes** → `left join fetch`.
- Session ouverte pendant la vue : l'entité est mutée en place → **snapshot avant**.
- `@Modifying` sans vidage des écritures laisse un état incohérent → `flushAutomatically`.
- Une violation d'intégrité (suppression d'une ligne référencée) doit être **attrapée** et convertie en message.
- Limite d'envoi dépassée → exception dédiée → page d'erreur dédiée.
- Hibernate 7 : `cast(x as LocalDate)` ; pas de `SchemaExport` (utiliser les mappings des métadonnées).

### 15.3 Spring Security
- `hasRole("X")` correspond à l'autorité `ROLE_X`.
- Un compte désactivé lève une exception dédiée → l'aiguiller vers un message dédié.
- Un seul gestionnaire de succès / d'échec (le deuxième remplace le premier).
- Ressources publiques de la page de connexion (voir chapitre 14).

### 15.4 SQL Server
Voir 6.3 et 6.8.

### 15.5 Front
- Une `<select multiple>` ne se désélectionne pas au clic simple → script de bascule.
- Une carte en `overflow: hidden` rogne une liste absolue → carte en `overflow: visible` quand elle contient une liste
  déroulante, avec coins arrondis du pied conservés.
- `<dialog>` : `showModal()` / `close()` ; Échap géré nativement.
- Graphiques : conteneur de hauteur fixe + `maintainAspectRatio: false` ; étiquettes longues tronquées, info-bulle complète ;
  locale fixée pour les séparateurs.

---

## 16. Anti-patterns à éviter

1. Règle **uniquement à l'écran**.
2. Valeur **dérivée saisie** ou jamais recalculée.
3. **Erreur technique** visible, ou page 500 pour un cas prévisible.
4. Message **sans raison** ou différent d'un écran à l'autre pour la même situation.
5. **`alert()` / `confirm()`** du navigateur.
6. **Couleur seule** pour porter une information.
7. **Style ou couleur dans un template** ; CSS dispersé.
8. **Recherche JS sur Entrée** pour une liste paginée.
9. **Charger toute la table**, N+1, calcul de tableau de bord en mémoire.
10. **Cascade silencieuse** ou modification d'une clé étrangère historique.
11. Script de base **non idempotent** ou qui **invente des valeurs**.
12. Toucher à la **base de l'utilisateur** ; exécuter un build dans son dossier vivant.
13. **Annoncer « fait »** sans vérification ; masquer ce qui n'a pas été vérifié.
14. **Écraser** un fichier édité par l'utilisateur ; commiter sans demande.
15. **Répéter une remarque** que l'utilisateur a déjà faite.
16. **Sur-généraliser** : beaucoup de fichiers, de fragments, d'abstractions.
17. Sentinelles (`0`, `""`) à la place de `NULL`.
18. **Variantes de vocabulaire** (« Show », « View », « Open » pour la même chose).
19. Données de test **réelles** ou non reproductibles.
20. Document **obsolète** laissé à côté du nouveau.
21. Contourner une permission refusée.
22. Simuler un résultat que l'on n'a pas pu obtenir.

---

## 17. Modèles et annexes

### 17.1 Modèle de question
Question **autonome** ; 2 à 4 options distinctes ; la **recommandée en premier** avec « (Recommandé) » ; chaque option
dit ce qu'elle change. Exemple de sujet : « Comment afficher un total qui mélange des devises non converties ? ».

### 17.2 Modèle de rapport de fin
```
<Une ligne : ce qui est livré, et « rien n'est commité ».>

**<Thème 1>**
- <changement>, <où> (lien relatif)

**Vérifications** : <compilation, requêtes validées, pages rendues, tests de règle : chiffres>.
**Non vérifié** : <JavaScript dans un navigateur, SQL réel, …>.
**À faire de ton côté** : <scripts dans l'ordre, redémarrer, tester …>.
**Constats** : <écarts relevés hors périmètre>.
**Décision pour toi** : <seulement s'il y en a une>.
```
Livrable destiné à d'autres lecteurs : première ligne du message de remise « Écrit pour : … » (pas dans le fichier).

### 17.3 Fiche de règle (avant de coder une règle risquée)
Règle reformulée en 3 à 5 lignes · cas limites · écrans touchés · tables et contraintes touchées · messages prévus ·
tests prévus · questions restantes. À faire valider.

### 17.4 Définition de « terminé »
- [ ] Le comportement demandé est implémenté, **rien d'autre**.
- [ ] Contraintes propagées (6.6) ; règle recontrôlée côté service ; messages au format ; audit écrit.
- [ ] Aucun code mort ; largeur de ligne ; fins de ligne ; imports triés.
- [ ] Compilation de la copie OK ; requêtes validées ; pages rendues ; tests de règle OK ; CSS inutilisé OK.
- [ ] Schéma complet + migration (+ référentiels / données de test) cohérents.
- [ ] Documents à jour (scénario, guide utilisateur validé, conventions).
- [ ] Registre des remarques relu et appliqué.
- [ ] Rapport honnête (limites, actions de l'utilisateur, décisions, constats).
- [ ] **Rien n'est commité.**

### 17.5 Modèle de fichier de conventions d'un projet
```
# <Projet> – Conventions du projet
0. Règles d'or propres au projet
1. Le projet en une page (objet, pile, dossiers, modules/URLs, scripts, branches)
2. Chronologie et tableau des renversements
3. Méthode avec l'utilisateur (spécificités) + registre des remarques récurrentes
4. Protocole de changement (écarts à ce SKILL)
5. Base de données (nommage, contraintes, migrations, données)
6. Code (couches, requêtes, services, contrôleurs, exceptions, audit, sécurité, import)
7. Règles métier (résumé, renvoi au scénario)
8. Messages, erreurs, confirmations
9. UI / UX (design system, gabarits, listes, formulaires, dashboard)
10. Nommage et vocabulaire (glossaire des libellés, statuts)
11. Qualité de code
12. Vérification et tests (harnais, matrice, test manuel)
13. Documentation
14. Git
15. Environnement
16. Pièges rencontrés
17. Décisions anciennes à ne pas perdre
18. Propositions à valider
```

### 17.6 Checklist de démarrage d'un projet neuf
Fichier de conventions créé · README (installation, lancement) · `.gitignore` (secrets, cibles, envois) · fichier de
configuration d'exemple · schéma, référentiels, données de test, remise à zéro · compte applicatif à droits minimaux ·
gestion centralisée des messages et des exceptions · CSS et JS uniques · gabarits liste / formulaire / détail · harnais
de vérification versionné · jeu de documents · fins de ligne fixées.

### 17.7 Squelette d'un script de remplacements exacts (Python)
```python
import sys

def edit(path, pairs):
    s = open(path, encoding='utf-8', newline='').read()
    crlf = '\r\n' in s
    s = s.replace('\r\n', '\n')
    for old, new in pairs:
        if s.count(old) != 1:                       # exactement une occurrence, sinon échec explicite
            raise SystemExit(f'{path}: {s.count(old)} x {old[:80]!r}')
        s = s.replace(old, new)
    open(path, 'w', encoding='utf-8', newline='').write(s.replace('\n', '\r\n') if crlf else s)
```

### 17.8 Squelette d'une migration SQL idempotente
```sql
-- =====================================================================
-- NNN - <ce qui change et pourquoi>
--   Prérequis : …
-- Safe to run more than once.
-- =====================================================================
USE [db_name];
GO
SET NOCOUNT ON;
GO
IF EXISTS (SELECT 1 FROM dbo.t WHERE col IS NULL OR LTRIM(RTRIM(col)) = N'')
BEGIN
    SELECT id_t, date_add FROM dbo.t WHERE col IS NULL OR LTRIM(RTRIM(col)) = N'';
    THROW 50NNN, N'Rows without a value (listed above): fix them, then run this script again.', 1;
END
ELSE IF EXISTS (SELECT 1 FROM sys.columns
                WHERE object_id = OBJECT_ID(N'dbo.t') AND name = N'col' AND is_nullable = 1)
    ALTER TABLE dbo.t ALTER COLUMN col NVARCHAR(500) NOT NULL;
GO
```

### 17.9 Squelette d'une fonctionnalité JavaScript
```js
/*
 * <Fonctionnalité> ([data-feature]) : ce qu'elle fait, ses cas limites, ce qu'elle expose.
 */
(function () {
    document.querySelectorAll("[data-feature]").forEach(function (root) {
        // état local, fonctions, écouteurs ; erreurs réseau → phrase complète ; accès au stockage dans try/catch
    });
})();
```

### 17.10 Formats de message
| Sorte | Format | Exemple |
|---|---|---|
| Refus | `Sujet cannot be done: raison. Que faire.` | `Client Acme cannot be deleted: it is used by payments. Delete these payments or give them another client first.` |
| Échec | `Sujet could not be done: raison. Que faire.` | `The upload could not be saved: the server did not answer. Reload the page and try again.` |
| Règle de champ | `Field is required.` / `Field must …` / `Field cannot exceed N characters.` | `Amount must have at most 16 digits and 2 decimals.` |
| Référence disparue | `Field not found: choose a … in the list.` | `Client not found: choose a client in the list.` |
| Introuvable | `Sujet not found: it does not exist or has been deleted.` | |
| Succès | `<Subject> <identifier> <past participle>.` | `Invoice S005 validated.` |
| Bandeau | `État : raison. Que faire.` | `Matching blocked: this payment has no amount yet…` |
| Confirmation | `Verbe sujet identifiant ? Conséquence.` | `Delete payment P-1001? Its history and attachments are deleted too.` |
| Import | `The file cannot be imported: <position> has <problème>. Fix the file and import it again.` | `…CSV row 5 has an invalid amount (abc)…` |

### 17.11 Glossaire
**Harnais** : outils de vérification hors environnement complet. **Scratchpad / dossier de travail** : dossier temporaire
de session. **Flash** : message de page transmis après redirection. **Chip** : filtre actif retirable. **Pastille à
bascule** : filtre à deux états. **Combobox** : barre de recherche à suggestions. **Porteur** : enregistrement qui porte
les liens d'un groupe. **Dérivé** : valeur calculée, jamais saisie. **Idempotent** : peut être rejoué sans effet
supplémentaire. **Cascade de contrainte** : propagation d'une contrainte de la base jusqu'à l'affichage et aux documents.

---

## 18. Propositions pour faire évoluer ce SKILL **[À valider]**

1. **Découper** en un `SKILL.md` court (règles d'or, collaboration, protocole) + des fichiers de référence chargés à la
   demande (base de données, front, vérification, documentation, pièges) pour réduire le contexte consommé.
2. **Un SKILL par pile** (Java/Spring, SQL Server, Thymeleaf/HTML/CSS/JS, génération de documents) qui renvoie à celui-ci.
3. **Registre global des remarques** de l'utilisateur, au-delà de chaque projet (ce qu'il répète d'un projet à l'autre).
4. **Modèles de scripts** versionnés (édition à remplacements exacts, harnais de rendu, validation de requêtes sans base,
   détection de code mort, génération de données de test, génération de `.docx`).
5. **Décisions d'architecture** courtes (une page, date, contexte, décision, conséquences) pour chaque règle structurante.
6. **Liste de contrôle de sécurité** exécutée avant chaque livraison de fonctionnalité exposée.
7. **Tests de navigateur** automatisés (parcours critiques) pour compenser l'impossibilité d'exécuter le JavaScript.
8. **Catalogue de messages** centralisé et testé (format « quoi : raison. que faire. »).
9. **Mesure** : après chaque sprint, noter les remarques que l'utilisateur a dû répéter, pour améliorer ce SKILL.
