# Invoice Manager – scénario métier (point au 26/11/2026)

Mise au point de tout ce qui est en place **avant le sprint du taux de change**.

## 1. À quoi sert l'application

La finance reçoit des **paiements bancaires** : relevés HSBC en USD, relevés standards en ZAR, ou saisie manuelle.
Chaque paiement doit être **rapproché** (matching) des **GP invoices**, les factures du système interne (GP).
L'application suit ce rapprochement, paiement par paiement, jusqu'à ce que le total des GP invoices couvre exactement le montant facturé (**invoice amount**).

## 2. Qui fait quoi


| Rôle             | Peut                                                                                                                                                                                                                        |
| ----------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **MEMBER**        | Tout le travail courant : paiements (création, import, édition, suppression), clients, devises, GP invoices (création, modification, suppression des GP non validées), liens GP, notes, liaison de paiements, dashboard |
| **ADMINISTRATOR** | Tout ce que fait un member, plus :**valider** une GP invoice, supprimer une GP validée, gérer les **utilisateurs**, consulter l'**audit**                                                                                 |

- Un utilisateur **INACTIVE** ne peut plus se connecter (« this account is inactive », montré seulement si le mot de
  passe est juste). Le désactiver, changer son rôle ou son mot de passe ferme ses autres sessions ouvertes.
- 5 échecs de connexion pour un email (ou 20 depuis une même adresse IP) en 15 minutes bloquent la connexion
  jusqu'à la fin des 15 minutes.
- Un administrateur ne peut changer ni son propre rôle ni son propre statut : il reste donc toujours un admin actif.
- Le mot de passe est choisi à la création (12 à 72 caractères ; **Generate** en propose un, **Copy** le copie pour
  le transmettre). Ensuite, chacun le change lui-même via
  « Change my password » (le mot de passe actuel est demandé).

## 3. Les objets


| Objet                                     | Ce que c'est                                                                          | Points clés                                                                                                                                                                                                                                         |
| ----------------------------------------- | ------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Payment**                               | Un paiement reçu en banque                                                           | Date, montant reçu + devise reçue (USD ou ZAR uniquement), client (obligatoire à la création, facultatif en édition), invoice amount + devise (optionnels, toujours ensemble, n'importe quelle devise), WHT (optionnel), **description obligatoire** (NOT NULL, migration 021), pièces jointes (obligatoires à la création, 20 MB max), note |
| **Client**                                | Celui qui paie                                                                        | Nom (= ce que donne la banque : nom, société, compte),**CID** = ID interne (CID001…), optionnel mais **unique** (migrations 020 et 022), pays (**optionnel**, migration 023), **Id link** (clients liés)                                                                                                  |
| **GP invoice**                            | Facture du système GP                                                                | GP ID unique (sans tenir compte de la casse), montant > 0, devise, date (optionnelle), statut PENDING VALIDATION → VALIDATED                                                                                                                        |
| **Lien GP** (`payment_details`)           | Une GP invoice rattachée à un paiement                                              | Une GP invoice appartient à**un seul** paiement                                                                                                                                                                                                     |
| **Historique** (`payment_history`)        | Le statut du paiement dans le temps                                                   | Le statut courant = la dernière ligne ; une ligne par changement de statut, par note, par lien GP créé                                                                                                                                            |
| **Groupe de paiements liés** (`id_link`) | Plusieurs paiements traités ensemble (ex. un client paie une facture en 2 virements) | Séquence`seq_id_link` ; le **porteur** = le paiement le plus ancien, qui porte tous les liens GP                                                                                                                                                    |
| **Audit**                                 | Journal de toutes les actions                                                         | Connexion, création, modification, suppression, validation, liaison, import…                                                                                                                                                                       |

## 4. Le scénario de bout en bout

1. **Le paiement arrive.**
   - Soit **import** d'un relevé : HSBC (USD) ou standard (ZAR), en CSV ou en Excel. Les paiements arrivent sans
     client ni invoice amount (mais toujours avec date, montant, devise et description), au statut NOT MATCHED,
     avec la note « Imported from fichier ».
   - Soit **création manuelle** (New payment), avec la pièce jointe, le client et la description. Pièce jointe :
     PDF, PNG, JPG, Excel, Word ou CSV seulement, et son contenu doit correspondre à son extension (un fichier
     renommé est refusé). PDF et images s'ouvrent dans le navigateur, les autres se téléchargent.
2. **On le complète** (Edit payment, puis retour sur la vue du paiement) : le client (facultatif en édition, pour
   pouvoir corriger un paiement importé sans client), puis l'**invoice amount** et sa devise. La date se saisit
   sans heure (un paiement garde son heure d'origine si on ne change pas le jour). Tant qu'il n'y a pas
   d'invoice amount, le matching est **bloqué** : le statut reste NOT MATCHED et un bandeau « Matching blocked »
   s'affiche. On peut quand même lier des GP en attendant.
3. **Si besoin, on lie plusieurs paiements** qui couvrent ensemble les mêmes factures (voir § 6).
4. **On rattache les GP invoices** dans la vue du paiement : on en choisit une dans la liste, ou on la crée dans la
   popup « New GP invoice ». Une GP nouvellement créée est en PENDING VALIDATION.
5. **Un administrateur valide** les GP invoices, depuis la liste des GP ou depuis la vue du paiement.
6. **Le statut se met à jour tout seul** à chaque action. Le paiement finit en **COMPLETED** quand toutes ses GP sont
   validées et que leur total égale l'invoice amount.

## 5. Les statuts d'un paiement (calculés, jamais saisis)

Le statut se calcule dans cet ordre ; la première règle vraie gagne :


| # | Condition                                                        | Statut                    | Couleur       |
| - | ---------------------------------------------------------------- | ------------------------- | ------------- |
| 1 | Aucune GP liée,**ou** un paiement du groupe sans invoice amount | **NOT MATCHED**           | gris          |
| 2 | Au moins une GP liée encore en PENDING VALIDATION               | **PENDING GP VALIDATION** | jaune         |
| 3 | Total GP < total invoice amount                                  | **PARTIAL**               | bleu`#608BA6` |
| 4 | Total GP = total invoice amount                                  | **COMPLETED**             | vert          |
| 5 | Total GP > total invoice amount                                  | **NOT RESOLVED**          | rouge         |

- Le **received amount** et le **WHT** n'entrent pas dans le calcul : on compare les GP à l'**invoice amount**.
- Dans un groupe, on compare la somme des GP du groupe à la somme des invoice amounts du groupe. Tous les paiements du groupe ont le même statut.
- **Ajouter une GP** est possible tant que l'invoice amount manque ou que le total GP est en dessous. C'est refusé en
  COMPLETED (« already fully matched ») et en NOT RESOLVED. **Modifier ou supprimer** un lien GP est toujours
  possible : c'est la sortie de NOT RESOLVED.
- **Recalcul** (avec une ligne d'historique si le statut change ou si une note est saisie) à chaque fois qu'on :
  - crée ou modifie un paiement ;
  - ajoute, modifie ou supprime un lien GP ;
  - valide une GP ;
  - **modifie une GP invoice utilisée**  ;
  - lie ou délie des paiements.
- Un paiement **sans historique** (cas d'anciens imports) est traité comme NOT MATCHED partout : liste, filtre,
  dashboard.

## 6. Paiements liés (groupes)

- **Lier** : dans la liste, « Link payments » fait apparaître des cases à cocher. La sélection est gardée même en
  changeant de page ou de filtre. Ensuite, « Link (N) » ouvre une popup d'aperçu qui montre ce que le groupe va
  devenir, et rien n'est enregistré avant « Confirm link ».
- **Trois cas** :
  1. aucun des paiements n'est lié → nouveau groupe (nouvelle valeur de la séquence) ;
  2. un seul groupe est concerné → les autres paiements le rejoignent ;
  3. plusieurs groupes sont concernés → ils sont **fusionnés** dans un nouveau groupe (avertissement dans l'aperçu).
- **Règles** :
  - au moins 2 lignes (un groupe compte pour une) ;
  - **un seul client, ou des clients liés entre eux** (voir « Clients liés ») ; des clients non liés : refusé ;
  - un paiement sans client reçoit le client des autres quand ils n'en ont qu'un ; quand ils ont **plusieurs clients**
    (liés), c'est refusé : on choisit d'abord son client ;
  - lier ne change jamais le client d'un paiement qui en a un ;
  - le porteur est le paiement le plus ancien, et tous les liens GP lui sont déplacés.
- **Affichage** : dans la liste, une ligne « mère » s'ouvre sur ses paiements ; dans la vue, on voit le matching,
  puis la mère, puis les paiements dépliables.
- **Délier** :
  - « Unlink » sur un paiement : il sort du groupe, sans lien GP, et revient en NOT MATCHED ;
  - si c'était le porteur, les liens GP passent au paiement suivant le plus ancien ;
  - dans un groupe de deux, délier l'un dissout le groupe ;
  - « Unlink all » dissout le groupe : **tous les liens GP sont supprimés** et chaque paiement revient en NOT MATCHED.
- Un paiement lié **ne peut pas être supprimé** : il faut d'abord le délier.
- **Supprimer un paiement** supprime aussi son historique, ses liens GP, ses pièces jointes **et leurs fichiers** dans le
  dossier d'upload (une fois la suppression validée en base ; un fichier verrouillé reste sur le disque).
- **Modifier un paiement lié** : son client change, **celui des autres ne change jamais** ; le nouveau client doit être
  le même que celui des autres ou lié avec lui, sinon c'est refusé (« choisis un client lié, ou délie le paiement »).

### Clients liés

- **Id link** : colonne `client.id_link` (NULL = client seul), avec **sa propre séquence** `dbo.seq_client_id_link`.
  Lier ou délier des clients n'écrit que cette colonne : **aucune clé étrangère n'est modifiée**, aucun paiement ne
  change de client (migration `022`, avec le renommage de la colonne `account_number` en `cid`).
- **Lier** : dans la liste des clients, « Link clients » fait apparaître des cases à cocher (choix gardé en changeant de
  page ou de filtre) ; « Link (N) » ouvre une popup d'aperçu, rien n'est enregistré avant « Confirm link ». Mêmes trois
  cas que les paiements (nouveau groupe, un groupe rejoint, groupes fusionnés avec avertissement), au moins 2 lignes
  (un groupe compte pour une). **Aucune restriction** : n'importe quels clients (pays, CID présent ou non).
- **Affichage** : pas de ligne mère ni de pli : les clients liés se suivent dans un **bloc teinté** avec une barre
  d'accent et une icône de lien. Un groupe n'est jamais coupé par la pagination ; il apparaît si l'un de ses clients
  correspond à la recherche (Client, CID, Country), avec tous les siens. Le tri se fait par blocs.
- **Délier** : dans « Edit client », la carte « Linked clients » liste les autres clients et « Unlink » fait sortir ce
  client du groupe (dans un groupe de deux, le groupe est défait). Autorisé même si des paiements de ces clients sont
  liés entre eux : ces paiements restent liés.
- **Paiements** : la liste des paiements filtrée par un client montre aussi les paiements des clients liés avec lui ;
  des paiements de clients liés entre eux peuvent être liés. Dans un groupe de paiements aux clients différents, chaque
  paiement garde son client ; la ligne mère (liste, vue, Excel) cite les clients séparés par une virgule.

## 7. GP invoices

- **Création** : depuis la liste GP, ou depuis la popup de la vue paiement. Elle est toujours créée en PENDING
  VALIDATION.
- **Validation** : administrateurs seulement (contrôlé aussi côté serveur). Elle recalcule le paiement qui utilise
  la GP. On ne « dévalide » jamais à la main.
- **Modification** d'une GP validée qui change réellement (GP ID, montant, devise, date) → elle **repasse en PENDING
  VALIDATION** et le paiement qui l'utilise est recalculé.
- **Suppression** : refusée tant qu'un paiement l'utilise ; une GP validée ne peut être supprimée que par un admin.
- **Unicité** : une GP ne peut être liée qu'à un seul paiement. Le message d'erreur donne un lien « Open … » vers le
  paiement qui l'utilise déjà.
- **Filtres de la liste** : GP ID, Status et **Payment** (All / **Unused** = libre, liée à aucun paiement / Used).

## 8. Import des relevés


| Format                                                  | Reconnu par                                                      | Colonnes                                                                                              | Devise reçue | Lignes ignorées                           |
| ------------------------------------------------------- | ---------------------------------------------------------------- | ----------------------------------------------------------------------------------------------------- | ------------- | ------------------------------------------ |
| **HSBC** (CSV, ou Excel à une feuille)                 | Son en-tête (Credit Amount, Debit Amount, Post Date, Narrative) | Montant = Credit Amount, date dd/MM/yyyy, description = Narrative                                     | **USD**       | Sans montant crédit (ce sont les débits) |
| **Standard** (CSV, ou Excel à partir de la 2e feuille) | Tout autre en-tête                                              | Date M/d/yyyy ou M/d/yy, montant, DESCRIPTION, REFERENCE → description « DESCRIPTION - REFERENCE » | **ZAR**       | Sans date                                  |
| **Unallocated ZAR** (Excel, export FNB des transactions non allouées) | La 1re feuille qui a les en-têtes TRX Date, Journal Entry, Reference, Client Name, Originating Debit Amount, Finance Comments (ordre libre) | **Débit** (argent reçu de la banque) → **paiement** : date = TRX Date, montant = Originating Debit Amount, description « Reference - Journal Entry », **client** = celui qui a exactement ce nom (aucun si aucun ou plusieurs clients l'ont), Finance Comments → note de la 1re ligne d'historique. **Crédit** (colonne facultative Originating Credit Amount, ligne sans débit) → **facture GP** **VALIDATED** dès l'import : GP ID = Journal Entry, montant = crédit, date = TRX Date, Finance Comments → note de sa 1re ligne d'historique ; tous les crédits sont importés : Journal Entry partagé par plusieurs crédits → `-2`, `-3`… à partir du 2e, sans Journal Entry → `NO JE <date> <montant>` (décision du 09/12, sans changer la base) ; GP ID déjà en base → ligne sautée (déjà importée) (décision du 26/11 : débit = paiement, crédit = GP) | **ZAR** | Sans date, ou ni débit ni crédit |
| **Unallocated USD** (Excel, export des transactions non allouées en dollars) | La 1re feuille qui a les en-têtes TRX Date, Journal Entry, Reference, Originating Master Name, Originating Debit Amount, Finance comment (feuille Data ; ses copies Data (2) et Detail1 n'ont pas Finance comment) | Comme l'unallocated ZAR, avec **Originating Master Name** comme nom client et **Finance comment** comme commentaire | **USD** | Comme l'unallocated ZAR |

- **Invoice amount à l'import** (tous les formats, décision du 24/11) : l'invoice amount d'un paiement importé = son **montant reçu**, dans la **devise reçue**. Le matching compare donc directement les GP liées au montant reçu (PARTIAL, COMPLETED ou NOT RESOLVED dès qu'une GP est liée).
- **Factures GP liées aux paiements du client** (unallocated ZAR et USD, décisions du 23/11 et du 26/11) : à l'import, les crédits (factures GP) d'un client trouvé par son nom sont liés à ses débits (paiements) du **même fichier**. S'il a plusieurs paiements, ils sont liés ensemble (mêmes règles que le bouton Link), puis chaque facture GP est liée au groupe, sur le paiement porteur, avec une ligne d'historique. Client non trouvé, ou sans paiement dans le fichier → la GP est créée mais pas liée.

- Montants acceptés : `1250.50`, `1,250.50` ou `1.250,50`. Un montant négatif est refusé.
- **Description obligatoire** : en HSBC la Narrative, en standard DESCRIPTION ou REFERENCE (au moins l'une). Une ligne
  sans description arrête l'import (« CSV row 5 has no narrative », « … has no description and no reference »).
  Les lignes ignorées (débits HSBC, lignes sans date) ne sont pas concernées.
- L'import se fait en deux temps : **aperçu** (les lignes ignorées sont marquées), puis **Import**. Le bouton est
  inactif tant qu'aucun fichier n'est choisi. Le fichier prévisualisé est **oublié** dès qu'on ouvre une autre page :
  en revenant, on le choisit à nouveau.
- Une ligne invalide **arrête tout l'import** et rien n'est enregistré. Le message donne la ligne et la raison, par
  exemple « CSV row 5 has an invalid amount (abc) ».
- Les valeurs vides sont enregistrées en **NULL** (jamais 0 ni "").

### Import des clients (Clients > Import)

La **customer list** du système interne (Excel). La feuille lue est celle dont la première ligne porte les huit
en-têtes, dans n'importe quel ordre ; les autres feuilles ne sont pas lues.

| En-tête                                       | Enregistré dans                                                                        |
| --------------------------------------------- | -------------------------------------------------------------------------------------- |
| Customer Number                               | **CID** (obligatoire, une seule fois dans le fichier)                                  |
| Customer Name                                 | **Client** (une ligne sans nom est **ignorée**)                                        |
| Address 1, Address 2, Address 3, City, State  | **Billing address** : les textes présents, joints par « , » (NULL si aucun)            |
| Country                                       | **Pays** de la liste du même nom (casse et accents ignorés) ; sinon **NULL**           |

- Un CID qu'un client a déjà **met à jour** ce client (nom, billing address, pays remplacés ; ses liens restent) ;
  un autre CID **crée** un client.
- Un pays absent ou inconnu (« DRC », « Congo (DRC) », numéro de TVA écrit dans la colonne…) laisse le pays **vide** ;
  l'aperçu le signale (« Country not found: left empty »).
- Aperçu puis Import, comme les relevés (le fichier prévisualisé est oublié dès qu'on ouvre une autre page) ; une
  ligne sans CID, un CID en double ou un texte trop long arrête tout l'import.
  Journal d'audit `IMPORT` (module `Client`).

## 9. Le reste

- **Clients** : nom obligatoire, pays facultatif (« Not provided »), CID unique s'il est saisi. La suppression est refusée si le
  client a des paiements ; supprimer un client d'un groupe de deux défait le groupe (voir « Clients liés »).
- **Devises** : code unique (en majuscules). **USD** ne peut être ni modifiée ni supprimée. La suppression est
  refusée si la devise est utilisée. USD est proposée en premier dans les listes.
- **Utilisateurs** (admin) : création avec mot de passe ; modification (nom, email unique, rôle, statut) sans mot de
  passe ; bouton Activate/Deactivate dans la liste. Chaque changement de statut est historisé.
- **Audit** (admin) : filtres utilisateur, IP, statut, action, module, dates. Détail des valeurs avant/après pour
  chaque ligne.
- **Dashboard** :
  - période = le mois en cours par défaut (raccourcis This month, Last month, Last 3 months, This year) ;
  - 4 KPI : Payments, Received in USD, Received in ZAR, GP invoices linked ;
  - 4 KPI de matching en dessous (sur les paiements de la période) :
    - **Allocated** = somme des GP liées aux paiements qui ont un invoice amount ;
    - **Unallocated** = somme de ces invoice amounts − Allocated (complémentaires : Allocated + Unallocated = invoice
      amounts ; négatif si les GP dépassent) ;
    - ces deux montants sont **par devise de l'invoice amount** (une GP compte dans la devise de l'invoice amount de
      son paiement), jamais additionnés entre devises. Chaque tuile montre **une devise à la fois**, USD d'abord
      (USD à 0.00 quand la période n'a aucun invoice amount) ; « ‹ 1 / 3 › » passe à la devise suivante ou précédente,
      sans changer la taille de la tuile. Explication au survol de l'icône ⓘ ;
    - **Without invoice amount** = N (n % des paiements) : matching bloqué ;
    - **Without client** = N (n % des paiements) : client pas encore choisi ;
    - ces deux derniers ont un lien « Open payments » vers la liste filtrée (cases correspondantes cochées) ;
  - 3 graphiques avec leur vue table : Matching status (camembert), Top clients, Payments per day/week/month ;
  - un clic sur une barre, une part ou une ligne ouvre la liste des paiements déjà filtrée ;
  - bouton « Export report » : télécharge un Excel de la période (`/dashboard/report`) en 3 feuilles. Feuille
    **Payments**, colonnes Description, Date, Client, Country, Invoice amount, Currency, Gp Id, Gp amount, Currency,
    STATUS, Comment :
    - un paiement seul = une ligne ; s'il a plusieurs GP, elles se suivent sur les lignes d'en dessous (les autres
      cellules restent vides) ;
    - des paiements liés = un bloc : une ligne colorée « The next N are linked » (client, total des invoice amounts,
      statut du groupe), puis une ligne par paiement avec, à côté, les GP du groupe, puis une ligne vide ;
    - un groupe dont un paiement est dans la période est repris en entier ; le plus récent en premier, comme la liste.
    - **Comment** : PARTIAL = « Unallocated : montant » ; NOT MATCHED avec invoice amount = « Unallocated : montant
      (no GP invoice) » ; NOT MATCHED sans invoice amount = « No invoice amount » (+ « no GP invoice » s'il n'y a
      aucune GP) ; PENDING GP VALIDATION = les GP non validées ; NOT RESOLVED = de combien les GP dépassent l'invoice
      amount ; COMPLETED = vide ;
  - feuille **No invoice amount** : les paiements de la période sans invoice amount, avec l'amount received ;
  - feuille **GP not linked** : les GP invoices liées à aucun paiement, depuis toujours (sans limite de période) : Gp Id, Gp
    amount, Currency, Invoice date, STATUS de la GP.
- **Liste des paiements** : filtres Clients, Countries, Status, Currency received, dates. Trois pastilles à bascule
  se placent sur une même ligne, à côté des listes clients et pays, sous Status et Currency received : **Without
  client**, **Without invoice amount** et **Linked payments** (les paiements liés entre eux) ; les boutons (Filter,
  Reset, Link payments) sont juste en dessous, à côté des dates. Un groupe lié apparaît si l'un de ses paiements
  correspond. Filtrer par un client montre aussi les paiements des clients liés avec lui.
- **Lien GP** (Link a GP invoice, Edit d'un lien) : ce n'est pas un filtre mais le choix d'**une** GP, donc une barre
  de recherche avec suggestions (`data-combobox`) : on tape un GP ID ou un montant, la liste de suggestions se
  filtre, un clic (ou flèches + Entrée) met la GP choisie **dans la barre elle-même**. Retaper oublie le choix ; du
  texte sans choix est refusé (« GP invoice not chosen: click one in the list. »). Une GP créée dans la popup est
  ajoutée et choisie dans la barre.
- **Listes** : filtres en une ligne, chips de filtres actifs, pagination, tri par colonne en JS (page affichée
  seulement), clic sur une ligne pour ouvrir.
- **Affichage** : montants `1,234.56`, compteurs `1,234`, dates `yyyy-MM-dd` sans heure (affichages et formulaires),
  statuts en MAJUSCULES et en couleur avec icône.
- **Net amount d'un client** (décision du 24/11) : comme la colonne Net Amount de GP, **débits − crédits** = montants reçus sur ses paiements (débits) − montants des GP liées à ces paiements (crédits), toutes dates, **par devise** (0.00 quand débits et crédits s'annulent ; « None » seulement pour un client sans paiement ni GP ; filtres **Net amount min / max** dans la liste des clients : un client est gardé quand son net dans une de ses devises est entre les bornes ; **positif** = argent reçu non alloué, négatif = plus de GP que d'argent reçu ; décision du 26/11, même signe dans la Money history et le rapport Excel). Affiché dans la liste des clients (colonnes CID, Client, Country, Net amount ; un clic sur la ligne ouvre la liste des paiements filtrée sur ce client), dans le Top clients du dashboard (toutes dates, pas seulement la période) et dans le rapport Excel (colonne **Journal entry** après Description, qui ne garde que la description sans le journal entry — affichage seulement ; paiements et GP d'un groupe sur des lignes séparées, **triés par date** (le paiement d'abord le même jour), avec le **Net amount cumulé** sur chaque ligne : un paiement ajoute son montant reçu, une GP retire le sien — paiement 500 → 500, GP 300 → 200 (décision du 24/11) ; colonnes Amount received et Net amount, sur la ligne du paiement seul ou du groupe).
- **Money history** (vue paiement, décision du 19/11) : chaque paiement du groupe = **débit** (montant reçu), chaque GP liée = **crédit** (montant GP, date de la GP sinon date du lien), référence = le **Journal Entry** (pour un paiement : extrait de sa description « Reference - Journal Entry », sa dernière partie si c'est un nombre, « None » sinon — affichage seulement, rien en base ; pour une GP : son GP ID), triés par date, avec le **net amount** (débits − crédits) après chaque ligne et une ligne de total **par devise** (pas de taux de change : deux devises ne s'additionnent jamais). Calculé dans le navigateur (`js/money-history.js`).
- **Vocabulaire du matching** (tuiles de la vue) : Invoice total, Allocated, **Unallocated**, Over-allocated by.

## 10. Les devises : ce qui n'est PAS encore appliqué

Aujourd'hui, **aucune conversion de devise n'existe**. Les montants sont additionnés et comparés **tels quels**,
quelle que soit leur devise :


| Endroit                                                                            | Ce qui se passe aujourd'hui                                                                                              | Risque                                                                                                   |
| ---------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------ | -------------------------------------------------------------------------------------------------------- |
| **Matching** (§ 5)                                                                | Total des GP (chacune dans sa devise) comparé au total des invoice amounts (chacun dans sa devise),**en nombres bruts** | Une GP en USD de 1 000 « couvre » un invoice amount de 1 000 ZAR : faux COMPLETED ou faux NOT RESOLVED |
| **Groupe de paiements**                                                            | Les totaux additionnent des devises différentes ; l'écran affiche « Mixed » quand elles diffèrent                   | Total sans signification si les devises diffèrent                                                       |
| **Vue paiement** (tuiles Invoice total, Allocated, Unallocated, Over-allocated by) | Chiffres bruts, sans devise de référence                                                                               | Même risque que le matching                                                                             |
| **Received amount**                                                                | USD ou ZAR, jamais converti ; n'entre plus dans le matching                                                              | –                                                                                                       |
| **WHT**                                                                            | Stocké seulement (devise de l'invoice), n'entre dans aucun calcul                                                       | À décider : invoice amount net ou brut de WHT ?                                                        |
| **Dashboard**                                                                      | Totaux**séparés par devise reçue** (USD, ZAR), jamais additionnés entre eux                                          | Pas de total consolidé                                                                                  |
| **Dashboard – Allocated / Unallocated**                                            | **Par devise de l'invoice amount** (décision du 26/11), une devise à la fois (USD d'abord) ; une GP dans une autre devise compte telle quelle dans celle de son paiement | Pas de total consolidé ; une GP d'une autre devise fausse le chiffre de sa devise       |
| **Liste GP / libellés**                                                           | Montant affiché avec sa devise (`S005 - 1,000.00 USD`)                                                                  | –                                                                                                       |

**Ce qu'il faudra décider pour le sprint du taux de change :**

1. La **devise de référence** du matching : USD ? Celle de l'invoice ?
2. **Quel taux** : à la date du paiement, à la date de la GP invoice, ou taux du jour ?
3. **D'où vient le taux** : saisi à la main dans une table (date, devise, taux) ou importé ?
4. **Tolérance d'écart** de conversion pour passer en COMPLETED (arrondis) ?
5. Faut-il **figer** le taux utilisé au moment du matching (historique), ou recalculer à chaque fois ?
6. Le **WHT** entre-t-il dans la comparaison ?
7. Faut-il un **total consolidé** au dashboard, et dans quelle devise ?
8. Faut-il **recalculer tous les statuts existants** après la mise en place, via un script de migration ou une
   action ?

## 11. État technique à retenir

- **Migrations à lancer** si ce n'est pas fait : `019` (index sur `payment.date_payment`), `020` (CID
  unique : le script liste les doublons et s'arrête s'il y en a), `021` (description NOT NULL : le script liste
  les paiements sans description et s'arrête s'il y en a) et `022` (`account_number` renommé `cid`, index
  `UQ_client_cid`, colonne `client.id_link` et séquence `seq_client_id_link` pour les clients liés) et `023`
  (`client.country_id` facultatif, pour les clients importés sans pays). `022` et `023` sont à lancer **avant** de
  démarrer la nouvelle version, sinon la validation Hibernate échoue.
- **Données de test** : `database/staging/fictif.sql` (24 mois, clients africains, 5 devises, tous les statuts ;
  purge en fin de fichier).
- **Statuts déjà en base** : ceux calculés avant la règle « invoice amount » (11/11) se corrigent à la prochaine
  action sur le paiement.
- **Messages et erreurs** :
  - `BusinessException` (message pour l'utilisateur), `FieldException` (sous un champ), `NotFoundException` (page 404
    avec la raison) ;
  - toute autre erreur = bug, page 500 générique ;
  - format des messages : « Subject cannot be done: reason. What to do. » ;
  - confirmations par la popup de l'application (`data-confirm`).
- **Vérification** : les règles sont recontrôlées côté service, même quand l'écran les empêche déjà.
- **Tests** : harnesses dans le scratchpad de la session (repositories, rendus des 54 pages, statuts, liaison, GP,
  comptes, import, règle invoice amount, CID unique).
