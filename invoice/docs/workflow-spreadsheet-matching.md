# Rapprochement des spreadsheets avec les factures GP

Ce document décrit comment un spreadsheet (paiement reçu de la banque) est rapproché des factures internes GP, et comment son statut évolue.

## 1. Vocabulaire

| Terme | Description |
|---|---|
| **Spreadsheet** | Information reçue de la banque, liée à une facture client (`invoice_id`, `invoice_amount`). Le montant utilisé pour le rapprochement est le **`received_amount`**. |
| **Facture GP** | Facture du système interne, identifiée par son `gp_id`. Une facture GP a **un seul montant** et **une seule devise**. |
| **Lien** (`spreadsheet_details`) | Une ligne qui relie un spreadsheet à un `gp_id`, avec le montant et la devise de la facture GP. |
| **Historique** (`spreadsheet_history`) | Journal des statuts et des notes d'un spreadsheet. |

La relation est **many-to-many** :
- un spreadsheet peut être relié à plusieurs factures GP ;
- une facture GP peut être reliée à plusieurs spreadsheets.

> La devise est saisie, enregistrée et affichée, mais **aucune règle de calcul ne l'utilise** pour l'instant. Tous les montants sont considérés comme étant dans la même devise.

## 2. Le groupe de rapprochement

L'écran `view.html` n'affiche pas un spreadsheet isolé, mais son **groupe de rapprochement** : tous les spreadsheets et toutes les factures GP reliés entre eux, directement ou par ricochet.

```
INV-001 ──┐
          ├── S005 ── INV-003 ── S007
INV-002 ──┘
```

Dans cet exemple, INV-001, INV-002 et INV-003 font partie du même groupe, avec S005 et S007. **Ouvrir n'importe lequel de ces spreadsheets affiche le même écran et le même statut.**

Le groupe n'est pas stocké en base. Il est recalculé à chaque affichage en suivant les liens de `spreadsheet_details`.

## 3. Calcul du statut

Pour le groupe, on compare deux totaux :

- **Total received** = somme des `received_amount` des spreadsheets du groupe ;
- **Total GP** = somme des montants des factures GP **distinctes** du groupe. Une facture GP reliée à deux spreadsheets n'est comptée **qu'une fois**.

| Situation | Statut | Affichage | Action proposée |
|---|---|---|---|
| Aucune facture GP liée | **NOT MATCHED** | « No GP invoice linked yet » | Ajouter une facture GP |
| Total GP < Total received | **PARTIAL** | Allocated (total GP) et Unallocated (received − GP) | Ajouter une facture GP |
| Total GP > Total received | **NOT MATCHED** | Remaining to cover (GP − received) | Relier un autre spreadsheet |
| Total GP = Total received | **COMPLETED** | Fully matched | Modifier ou supprimer seulement |

Le statut est **toujours recalculé**, jamais saisi à la main. Il peut donc changer plusieurs fois avant que tout concorde.

```mermaid
stateDiagram-v2
    [*] --> NOT_MATCHED : création du spreadsheet
    NOT_MATCHED --> PARTIAL : ajout GP (GP < received)
    NOT_MATCHED --> COMPLETED : ajout GP (GP = received)
    PARTIAL --> PARTIAL : ajout GP (GP toujours < received)
    PARTIAL --> COMPLETED : ajout GP (GP = received)
    PARTIAL --> NOT_MATCHED : ajout GP (GP > received)
    NOT_MATCHED --> COMPLETED : lien d'un autre spreadsheet (received = GP)
    NOT_MATCHED --> PARTIAL : lien d'un autre spreadsheet (received > GP)
    COMPLETED --> PARTIAL : modification ou suppression
    COMPLETED --> NOT_MATCHED : modification ou suppression
```

## 4. Déroulement

### 4.1 Création d'un spreadsheet
Le spreadsheet est créé **sans facture GP**. Son statut est **NOT MATCHED**, et une première entrée d'historique est écrite avec la note éventuelle.

### 4.2 Ajouter une facture GP (statut sans GP ou PARTIAL)
Sur `view.html`, le formulaire **Add GP invoice** demande le `gp_id`, le montant, la devise et une note facultative.

- **Nouveau `gp_id` :** le lien est créé avec le montant saisi.
- **`gp_id` existant, même montant :** le lien est créé avec le montant et la devise existants. Les spreadsheets déjà reliés à ce GP rejoignent le groupe.
- **`gp_id` existant, montant différent :** un **écran d'avertissement** (`gp-confirm.html`) s'affiche avant tout enregistrement. Il montre :
  - les spreadsheets déjà reliés à ce GP et leur statut actuel ;
  - la situation actuelle de ce groupe ;
  - la situation après le changement.

  Si l'utilisateur **confirme**, le nouveau montant est appliqué à **toutes** les lignes de ce GP, puis le lien est créé. S'il **annule**, rien n'est modifié.
- **`gp_id` déjà relié à ce spreadsheet :** l'ajout est refusé. Pour changer le montant, il faut utiliser **Edit**.

L'ajout n'est possible que si une partie du montant reçu n'est pas encore allouée (Total GP < Total received). Il faut aussi que le spreadsheet ait un `received_amount`.

### 4.3 Relier un autre spreadsheet (Total GP > Total received)
Quand les factures GP dépassent le montant reçu, le formulaire **Link another spreadsheet** permet de choisir :
- un spreadsheet du **même client**, qui a un `received_amount` et ne fait pas déjà partie du groupe ;
- la facture GP du groupe à laquelle le relier.

Le lien reprend le montant et la devise de cette facture GP.

### 4.4 Modifier une facture GP
Le bouton **Edit** d'une ligne ouvre `gp-form.html`. Cette page liste tous les spreadsheets reliés à ce GP. Le nouveau montant (et la devise) est appliqué à **toutes** les lignes de ce `gp_id`. Aucun avertissement supplémentaire n'est affiché, car tous les spreadsheets concernés sont déjà visibles sur l'écran.

### 4.5 Supprimer un lien
Le bouton **Delete** supprime **une** ligne spreadsheet/GP. Les entrées d'historique rattachées à ce lien sont **supprimées en cascade**. Les statuts sont recalculés. Si ce lien était le seul qui reliait deux parties du groupe, le groupe se sépare en deux, et chaque partie a son propre statut.

### 4.6 Ajouter une note
Une note peut être ajoutée à tout moment depuis **Add note**. Elle est enregistrée avec le statut courant.

### 4.7 Modifier ou supprimer un spreadsheet
- **Modification** (par exemple changer le `received_amount`) : le statut de tout le groupe est recalculé.
- **Suppression** : les autres spreadsheets du groupe voient leur statut recalculé.

## 5. Règles de l'historique

Une entrée d'historique est créée quand il y a :

1. **une note** ;
2. **un lien GP créé** (`spreadsheet_details_id` renseigné) ;
3. **un changement de statut**.

| Spreadsheet | Quand une entrée est écrite |
|---|---|
| Spreadsheet sur lequel l'action est faite | note, lien créé ou changement de statut |
| Autres spreadsheets du groupe | seulement si **leur statut change**, avec la note automatique *« Status recalculated after a change on a linked spreadsheet »* |

L'historique n'est jamais modifié. Les anciens statuts restent visibles. Chaque entrée garde la date, le statut, le `gp_id` concerné, la note et **l'utilisateur connecté**.

## 6. Exemple complet

Spreadsheet **INV-001**, received **1 000**.

| # | Action | Total received | Total GP | Statut | Affichage |
|---|---|---|---|---|---|
| 1 | Création de INV-001 | 1 000 | 0 | NOT MATCHED | No GP invoice linked yet |
| 2 | Ajout de S005 = 600 | 1 000 | 600 | PARTIAL | Allocated 600 / Unallocated 400 |
| 3 | Ajout de S006 = 700 | 1 000 | 1 300 | NOT MATCHED | Remaining to cover 300 |
| 4 | Lien de INV-002 (received 300) à S006 | 1 300 | 1 300 | COMPLETED | Fully matched |

Après l'étape 4, ouvrir INV-001 ou INV-002 affiche le même écran avec le statut **COMPLETED**.

## 7. Écrans et routes

| Écran | Route | Rôle |
|---|---|---|
| `spreadsheet/view.html` | `GET /spreadsheets/view/{id}` | Groupe, résumé, liens GP, formulaires, historique |
| — | `POST /spreadsheets/view/{id}/details` | Ajouter une facture GP (avec avertissement si besoin) |
| `spreadsheet/gp-confirm.html` | (réponse au POST ci-dessus) | Avertissement avant le changement de montant d'un GP existant |
| — | `POST /spreadsheets/view/{id}/links` | Relier un autre spreadsheet |
| `spreadsheet/gp-form.html` | `GET /spreadsheets/view/{id}/details/{detailId}/edit` | Formulaire de modification d'un GP |
| — | `POST /spreadsheets/view/{id}/details/{detailId}/update` | Enregistrer la modification |
| — | `POST /spreadsheets/view/{id}/details/{detailId}/delete` | Supprimer un lien |
| — | `POST /spreadsheets/view/{id}/notes` | Ajouter une note |

## 8. Composants techniques

| Composant | Rôle |
|---|---|
| `SpreadsheetMatchingService` | Calcul du groupe, des totaux et du statut ; écriture de l'historique |
| `SpreadsheetDetailsService` | Ajout, lien, modification et suppression des liens GP ; notes ; aperçu de l'impact |
| `SpreadsheetDetailsController` | Routes `/spreadsheets/view/{id}/...` |
| `SpreadsheetMatchingDto` | Groupe calculé : spreadsheets, liens, montants GP, totaux, statut |
| `GpImpactDto` | Situation avant et après pour l'écran d'avertissement |
| `fragments/matching.html` | Badge de statut et cartes de résumé, réutilisés sur plusieurs écrans |

## 9. Prérequis

Le statut `NOT MATCHED` doit exister dans `spreadsheet_status`. Exécutez `database/migration_seed_spreadsheet_status.sql` si ce n'est pas déjà fait.
