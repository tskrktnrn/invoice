# Imports : paiements, factures GP et clients

Ce document décrit ce que font les deux imports de l'application, ligne par ligne : ce qui est créé, ce qui est
**ignoré**, ce qui est **sauté**, et ce qui **arrête** l'import.

- **Import des paiements** : `Payments > Import` (`/payments/import`). Relevés de banque (standard, HSBC) et exports
  des transactions non allouées (unallocated ZAR et USD), qui créent aussi des factures GP.
- **Import des clients** : `Clients > Import` (`/clients/import`). Liste des clients du système interne.

---

## 1. Ce qui est commun aux deux imports

### Déroulé

1. On choisit le fichier, puis **Preview** : le fichier est lu et ses lignes sont affichées **telles qu'elles sont
   dans le fichier**. Rien n'est enregistré.
2. **Import** enregistre. Le fichier lu à l'aperçu est gardé en session : pas besoin de le choisir une deuxième fois.

### Trois sorts possibles pour une ligne

| Sort | Ce que ça veut dire | Où on le voit |
|---|---|---|
| **Importée** | La ligne crée (ou met à jour) un enregistrement. | Compteur « to import » de l'aperçu. |
| **Ignorée** | La ligne ne contient pas de quoi créer quelque chose (pas de date, pas de montant…). Elle est laissée de côté **sans bloquer** l'import. | Ligne grisée, badge **Ignored**. |
| **Sautée** (factures GP uniquement) | La ligne est valide, mais son GP ID est déjà en base : elle a déjà été importée. | Badge **GP ID already in the database: skipped**. |

Une ligne **vide** (toutes les cellules lues sont vides) n'est ni importée ni ignorée : elle n'est pas comptée du tout.

### Ce qui arrête l'import (tout ou rien)

Une seule ligne **invalide** (date illisible, montant illisible ou négatif, texte obligatoire absent…) **arrête tout
l'import : rien n'est enregistré**, même les lignes valides. Le message donne la position et la raison, par exemple :

> The file cannot be imported: Excel row 12 in sheet FNB has an invalid amount (abc). Fix the file and import it again.

On corrige le fichier et on recommence.

### Fichiers acceptés

| | Paiements | Clients |
|---|---|---|
| Formats | `.csv`, `.xls`, `.xlsx` | `.xls`, `.xlsx` |
| Taille maximale | 20 Mo | 20 Mo |
| Fichier vide | Refusé | Refusé |

Les noms des colonnes sont comparés **sans tenir compte de la casse ni des espaces** (`TRX Date` = `trx date` =
`TRXDate`).

---

## 2. Import des paiements : comment le format est reconnu

Le format est choisi **par les en-têtes**, dans cet ordre :

1. **Unallocated** (Excel seulement) : la **première feuille** dont la **première ligne** contient tous les en-têtes
   d'un des deux formats unallocated (dans n'importe quel ordre). Pour chaque feuille, le format ZAR est essayé avant
   le format USD. Les autres feuilles ne sont pas lues.
2. **HSBC** : les quatre premières colonnes de l'en-tête sont exactement `Credit Amount`, `Debit Amount`,
   `Post Date`, `Narrative`, **dans cet ordre** (CSV ou Excel). En Excel, il faut en plus que le classeur n'ait
   **qu'une seule feuille**.
3. **Standard** : tout autre fichier.

| Format | Reconnu par | Devise | Feuilles lues (Excel) |
|---|---|---|---|
| Unallocated ZAR (FNB) | `TRX Date`, `Journal Entry`, `Reference`, `Client Name`, `Originating Debit Amount`, `Finance Comments` | ZAR | La première feuille qui a ces en-têtes |
| Unallocated USD | `TRX Date`, `Journal Entry`, `Reference`, `Originating Master Name`, `Originating Debit Amount`, `Finance comment` | USD | La première feuille qui a ces en-têtes |
| HSBC | `Credit Amount`, `Debit Amount`, `Post Date`, `Narrative` | USD | La seule feuille |
| Standard | Tout le reste | ZAR | **À partir de la 2e feuille** (la 1re n'est jamais lue) |

Dans le fichier USD, c'est `Finance comment` qui permet de choisir la feuille **Data** : ses copies (`Data (2)`,
`Detail1`) n'ont pas cette colonne et sont donc écartées. Si `Finance comment` manque, le fichier n'est pas reconnu
comme unallocated.

La colonne `Originating Credit Amount` est **facultative** dans les deux fichiers unallocated. Sans elle, les
crédits sont simplement ignorés.

---

## 3. Fichiers unallocated (ZAR et USD)

Chaque ligne est soit un **débit** (argent reçu de la banque → un **paiement**), soit un **crédit** (→ une **facture
GP**).

### Débit, crédit ou rien ?

Un montant est considéré comme **donné** s'il contient au moins un chiffre de 1 à 9. Donc `0`, `0.00`, `-` ou
`- 0` (formats comptables) comptent comme **pas de montant**.

| Date (`TRX Date`) | Débit | Crédit | Journal Entry | Résultat |
|---|---|---|---|---|
| vide | – | – | – | **Ignorée** |
| oui | oui | (peu importe) | (peu importe) | **Paiement** (le crédit éventuel de la même ligne n'est pas lu) |
| oui | non | oui | oui | **Facture GP**, GP ID = Journal Entry (`-2`, `-3`… s'il est partagé ; **sautée** si ce GP ID est déjà en base) |
| oui | non | oui | vide | **Facture GP**, GP ID généré `NO JE <date> <montant>` |
| oui | non | non | – | **Ignorée** |

Un paiement n'a pas besoin de Journal Entry : il lui faut seulement une `Reference` ou un `Journal Entry` pour sa
description.

### Ligne de débit → paiement

| Champ du paiement | Vient de |
|---|---|
| Date | `TRX Date` (cellule date Excel, ou texte `M/d/yyyy` / `M/d/yy`) |
| Montant reçu | `Originating Debit Amount` |
| Devise reçue | ZAR ou USD selon le fichier |
| Invoice amount | **Le montant reçu**, dans la même devise |
| Description | `Reference - Journal Entry` (seulement les parties non vides), coupée à 500 caractères |
| Client | Le client qui a **exactement ce nom** (`Client Name` en ZAR, `Originating Master Name` en USD), sans tenir compte de la casse ni des espaces |
| Historique | 1re ligne **NOT MATCHED**, note « Imported from <fichier> » suivie de « . Finance comments: … » si la ligne en a un |

**Client non trouvé** : le paiement est **quand même importé, sans client**, et l'aperçu affiche « Client not found:
left empty ». C'est le cas quand aucun client n'a ce nom, ou quand **plusieurs** clients l'ont (on préfère aucun
client à un mauvais). Le client se choisit ensuite avec *Edit payment*.

**Arrête l'import** : date illisible, montant illisible ou négatif, ni `Reference` ni `Journal Entry`.

### Ligne de crédit → facture GP

| Champ de la facture GP | Vient de |
|---|---|
| GP ID | `Journal Entry` (voir ci-dessous les GP ID générés ; 50 caractères maximum, suffixe compris) |
| Montant | `Originating Credit Amount` |
| Devise | ZAR ou USD selon le fichier |
| Date de la facture | `TRX Date` |
| Statut | **VALIDATED** directement (pas de validation par un admin) |
| Historique | Une ligne VALIDATED, même note que pour un paiement (« Imported from … », + Finance comments) |

**Tous les crédits sont importés**, même sans Journal Entry. Le GP ID devant être unique (contrainte de la base, qui
n'est pas modifiée), il est généré quand le Journal Entry ne suffit pas :

| Cas | GP ID donné | Exemple |
|---|---|---|
| Journal Entry utilisé par un seul crédit du fichier | Le Journal Entry | `57815` |
| Journal Entry partagé par plusieurs crédits du fichier (une écriture GJ pour plusieurs clients) | Le 1er garde le Journal Entry, les suivants reçoivent `-2`, `-3`… dans l'ordre du fichier | `57815`, `57815-2`, `57815-3` |
| Pas de Journal Entry | `NO JE` + date (`yyyy-MM-dd`) + montant (même suffixe s'il y en a plusieurs identiques) | `NO JE 2022-02-01 63266.87` |

L'aperçu affiche « GP ID: … » sur chaque crédit dont le GP ID est généré.

Le GP ID ne dépend que du fichier : **réimporter le même fichier redonne les mêmes GP ID**, qui sont alors sautés.

**Sautée** (badge *GP ID already in the database: skipped*, ne bloque pas) : le GP ID est déjà **en base** (sans
tenir compte de la casse), la ligne a donc déjà été importée.

**Arrête l'import** : GP ID de plus de 50 caractères, date ou montant illisible, montant négatif.

### Liaison automatique des factures GP aux paiements du client

À l'import, pour chaque client **trouvé par son nom**, les crédits (factures GP) et les débits (paiements) **du même
fichier** sont rapprochés :

1. Si le client a **plusieurs** paiements dans le fichier, ils sont **liés ensemble** en un groupe (mêmes règles que
   le bouton *Link*). Chaque paiement reçoit une ligne d'historique « Linked: … ».
2. Chaque facture GP du client est **liée au groupe**, sur le paiement porteur (le plus ancien), avec une ligne
   d'historique « GP invoice X linked by the import (…) ».
3. Le statut est recalculé : l'invoice amount étant le montant reçu, le paiement devient **PARTIAL** (GP < reçu),
   **COMPLETED** (GP = reçu) ou **NOT RESOLVED** (GP > reçu).

Une facture GP **n'est pas liée** (elle est créée seule) quand :

- le nom du client de sa ligne n'est pas trouvé (ou est porté par plusieurs clients) ;
- le client n'a **aucun débit** (paiement) dans le fichier ;
- elle a été sautée (GP ID déjà en base).

L'aperçu l'indique sur chaque crédit : « Credit: GP invoice, linked to the payments of its client » ou « … not linked
(client not found, or no payment of the client in the file) ».

Seuls les paiements **du fichier importé** sont pris en compte : les paiements que le client a déjà en base ne sont
pas liés.

### Net amount

Partout dans l'application (liste des clients, dashboard, vue du paiement, rapport Excel), le **Net amount** suit la
colonne Net Amount du fichier : **débits − crédits**, c'est-à-dire argent reçu − factures GP liées. **Positif** = de
l'argent reçu pas encore alloué ; **négatif** = plus de factures GP que d'argent reçu.

---

## 4. Relevés HSBC

| Colonne | Obligatoire | Format | Devient |
|---|---|---|---|
| `Credit Amount` | Oui | `1250.50`, `1,250.50` ou `1.250,50` | Montant reçu (et invoice amount) |
| `Debit Amount` | Non | – | **Non lu** |
| `Post Date` | Oui | `dd/MM/yyyy` (`03/11/2026`) | Date du paiement |
| `Narrative` | Oui | Texte | Description |

- **Ignorée** : pas de `Post Date`, ou `Credit Amount` **vide** (ce sont les débits).
- **Arrête l'import** : date illisible, montant illisible ou négatif, pas de `Narrative`.
- Devise : **USD**. Pas de client : il se choisit ensuite avec *Edit payment*.

> Attention : contrairement aux fichiers unallocated, un `Credit Amount` écrit `0` ou `0.00` n'est **pas** vide :
> la ligne donne un paiement de 0. Vider ces cellules avant l'import si ce sont des débits.

---

## 5. Relevés standard

| Colonne | Obligatoire | Format | Devient |
|---|---|---|---|
| A – `Date` | Oui | `M/d/yyyy` ou `M/d/yy` (`11/3/2026`), ou cellule date Excel | Date du paiement |
| B – `Amount` | Oui | `1250.50`, `1,250.50` ou `1.250,50` | Montant reçu (et invoice amount) |
| C – `DESCRIPTION` | Une des deux | Texte | Description |
| D – `REFERENCE` | Une des deux | Texte | Ajoutée à la description : « DESCRIPTION - REFERENCE » |

- Les colonnes sont lues **par position** (A à D), pas par leur nom.
- En Excel, seules les feuilles **à partir de la 2e** sont lues. La ligne d'en-tête de chaque feuille (celle dont la
  colonne A vaut `Date`) est passée.
- **Ignorée** : pas de date.
- **Arrête l'import** : date illisible, `Amount` vide, illisible ou négatif, ni description ni référence.
- Devise : **ZAR**. Pas de client.

---

## 6. Formats acceptés (paiements)

| Donnée | Accepté |
|---|---|
| Montant | `1250.50`, `1,250.50`, `1.250,50` (le dernier séparateur est le séparateur décimal), espaces et parenthèses autour acceptés. **Négatif refusé.** |
| Date (standard, unallocated) | Cellule date Excel, ou texte `M/d/yyyy` ou `M/d/yy` |
| Date (HSBC) | `dd/MM/yyyy` |
| CSV | UTF-8, séparateur virgule, valeurs entre guillemets possibles (`""` pour un guillemet). Seules les **4 premières colonnes** sont lues ; l'en-tête doit en avoir au moins 4. |

---

## 7. Import des clients

La feuille lue est la première dont la **première ligne** contient les huit en-têtes, dans n'importe quel ordre :
`Customer Number`, `Customer Name`, `Address 1`, `Address 2`, `Address 3`, `City`, `State`, `Country`. Si aucune
feuille ne les a, l'import est refusé.

| Colonne | Devient |
|---|---|
| `Customer Number` | CID (obligatoire, 100 caractères max, une seule fois dans le fichier) |
| `Customer Name` | Nom du client (150 caractères max) |
| `Address 1` à `State` | Adresse de facturation : les parties non vides jointes par « , » (500 caractères max) |
| `Country` | Le pays de la liste qui a ce nom, sans tenir compte de la casse, des accents ni des espaces |

| Cas | Résultat |
|---|---|
| `Customer Name` vide | **Ignorée** |
| CID déjà porté par un client (sans tenir compte de la casse) | **Mise à jour** de ce client : nom, adresse, pays (ses liens restent) |
| Nouveau CID | **Création** d'un client |
| Pays vide ou inconnu | Client importé **sans pays** |
| `Customer Number` vide (avec un nom) | **Arrête l'import** |
| Même CID deux fois dans le fichier | **Arrête l'import** (le message donne les deux lignes) |
| Texte trop long | **Arrête l'import** |

---

## 8. Points d'attention

- **Réimporter le même fichier de paiements crée des doublons** : les paiements ne sont pas comparés à ceux déjà en
  base. Seules les factures GP sont protégées (GP ID déjà existant → sautée). Comme ces débits sautés ne sont pas
  liés, les paiements en double restent sans GP.
- **Le nom du client doit être exact** (casse et espaces mis à part) pour qu'un paiement unallocated reçoive son
  client et que ses factures GP soient liées. Un nom légèrement différent (« WorleyParson » / « WorleyParsons ») donne un
  paiement sans client et des GP non liées.
- **Tous les paiements (débits) d'un client dans le fichier deviennent un seul groupe**, sur toute la période du fichier. On
  peut défaire un groupe avec *Unlink all* dans la vue du paiement.
- **Les factures GP importées sont VALIDATED** sans passer par un administrateur.
- Le **Net amount** d'un client (liste des clients, dashboard) ne compte une facture GP que si elle est liée à un de
  ses paiements : une GP non liée n'est rattachée à aucun client.
- **Un même Journal Entry peut couvrir plusieurs lignes de crédit** (par exemple une écriture GJ pour plusieurs
  clients) : chacune devient une facture GP, avec un suffixe `-2`, `-3`… à partir de la deuxième. Le suffixe suit
  l'**ordre des lignes** : si on réimporte un fichier où ces lignes ont changé d'ordre ou où une ligne a été insérée
  avant, les GP ID ne correspondent plus aux mêmes lignes (une ligne peut être sautée à tort, ou créée en double).
- Si une facture GP saisie à la main porte déjà le Journal Entry d'un crédit (par exemple `57815`), ce crédit est
  sauté comme s'il avait déjà été importé.
