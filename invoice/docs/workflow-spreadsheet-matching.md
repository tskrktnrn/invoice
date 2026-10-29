# Rapprochement des spreadsheets avec les factures GP

Ce document décrit comment un spreadsheet (paiement reçu de la banque) est rapproché des factures internes GP, et comment son statut évolue.

## 1. Vocabulaire

| Terme | Description |
|---|---|
| **Spreadsheet** | Information reçue de la banque, liée à une facture client (`invoice_id`, `invoice_amount`). Le montant utilisé pour le rapprochement est le **`received_amount`**. |
| **Facture GP** | Facture du système interne, identifiée par son `gp_id`, avec son montant et sa devise. |
| **Ligne GP** (`spreadsheet_details`) | Une facture GP rattachée à un spreadsheet. |
| **Historique** (`spreadsheet_history`) | Journal des statuts et des notes d'un spreadsheet. |

La relation est **un spreadsheet pour plusieurs factures GP** :
- un spreadsheet peut avoir plusieurs factures GP ;
- une facture GP appartient à **un seul** spreadsheet. Il n'est pas possible de relier un autre spreadsheet.

> La devise est saisie, enregistrée et affichée, mais **aucune règle de calcul ne l'utilise**. Tous les montants sont comparés tels quels.

## 2. Calcul du statut

Le statut ne dépend que du spreadsheet ouvert. On compare :

- **Total received** = le `received_amount` du spreadsheet ;
- **Total GP** = la somme des montants de ses factures GP.

| Situation | Statut | Ajouter un GP | Modifier ou supprimer un GP |
|---|---|---|---|
| Aucune facture GP | **NOT MATCHED** | oui, si le montant reçu est renseigné | — |
| Total GP < Total received | **PARTIAL** | oui | oui |
| Total GP = Total received | **COMPLETED** | non | oui |
| Total GP > Total received | **NOT RESOLVED** | **non** | **oui, seule option** |

Le statut est **toujours recalculé**, jamais saisi à la main.

```mermaid
stateDiagram-v2
    [*] --> NOT_MATCHED : création du spreadsheet
    NOT_MATCHED --> PARTIAL : ajout GP (total < reçu)
    NOT_MATCHED --> COMPLETED : ajout GP (total = reçu)
    NOT_MATCHED --> NOT_RESOLVED : ajout GP (total > reçu)
    PARTIAL --> PARTIAL : ajout GP (total < reçu)
    PARTIAL --> COMPLETED : ajout GP (total = reçu)
    PARTIAL --> NOT_RESOLVED : ajout GP (total > reçu)
    NOT_RESOLVED --> PARTIAL : modification ou suppression (total < reçu)
    NOT_RESOLVED --> COMPLETED : modification ou suppression (total = reçu)
    COMPLETED --> PARTIAL : modification ou suppression
    COMPLETED --> NOT_RESOLVED : modification
    PARTIAL --> NOT_MATCHED : suppression du dernier GP
    COMPLETED --> NOT_MATCHED : suppression du dernier GP
```

## 3. Déroulement

### 3.1 Création d'un spreadsheet
Le spreadsheet est créé **sans facture GP**. Son statut est **NOT MATCHED** et une première entrée d'historique est écrite avec la note éventuelle.

### 3.2 Ajouter une facture GP
Sur la page du spreadsheet, le panneau **Add GP invoice** demande le `gp_id`, le montant, la devise et une note facultative.

L'ajout est refusé, avec un message, dans ces cas :
- le montant reçu du spreadsheet n'est pas renseigné ;
- le spreadsheet est déjà **COMPLETED** (tout est rapproché) ;
- le spreadsheet est **NOT RESOLVED** (les GP dépassent le montant reçu) : il faut d'abord modifier ou supprimer un GP ;
- le `gp_id` **existe déjà** (voir 3.3).

L'ajout est le geste sensible : un GP qui fait dépasser le montant reçu est enregistré, et le spreadsheet passe aussitôt en **NOT RESOLVED**. Quand l'ajout n'est pas possible, le panneau n'est pas affiché et la page explique pourquoi.

### 3.3 GP ID déjà utilisé
Un `gp_id` ne peut appartenir qu'à un seul spreadsheet. La comparaison ignore la casse (`s005` et `S005` sont le même GP).
- Si le GP appartient à **un autre spreadsheet** : message « GP invoice S005 is already used by spreadsheet INV-002 » avec un lien **Open INV-002** vers sa page.
- Si le GP est déjà sur **ce** spreadsheet : message qui renvoie vers **Edit** dans le tableau des GP.

Une contrainte unique en base (`UX_spreadsheet_details_gp_id`) garantit la même règle.

### 3.4 Modifier ou supprimer une facture GP (« U/D »)
Toujours possible, quel que soit le statut.
- **Edit** change le montant et la devise de cette ligne.
- **Delete** (avec confirmation du navigateur) supprime la ligne. Les entrées d'historique rattachées à cette ligne sont supprimées avec elle.

Le statut est recalculé après chaque action. C'est la seule issue d'un spreadsheet **NOT RESOLVED**.

### 3.5 Notes et spreadsheet
- Une note peut être ajoutée à tout moment depuis **Add note**.
- **Modifier** un spreadsheet (par exemple son montant reçu) recalcule son statut.
- **Supprimer** un spreadsheet supprime aussi son historique, ses pièces jointes (les lignes en base) et ses GP.

## 4. Règles de l'historique

Une entrée est créée quand il y a :
1. **une note** ;
2. **un GP ajouté** (`spreadsheet_details_id` renseigné) ;
3. **un changement de statut**.

L'historique n'est jamais modifié : les anciens statuts restent visibles. Chaque entrée garde la date, le statut, le GP concerné, la note et **l'utilisateur connecté**.

## 5. Exemple

Spreadsheet **INV-001**, montant reçu **1 000**.

| # | Action | Total GP | Statut | Ajout possible |
|---|---|---|---|---|
| 1 | Création | 0 | NOT MATCHED | oui |
| 2 | Ajout de S005 = 600 | 600 | PARTIAL (reste 400) | oui |
| 3 | Ajout de S006 = 700 | 1 300 | **NOT RESOLVED** (dépasse de 300) | **non** |
| 4 | Edit de S006 : 700 → 400 | 1 000 | COMPLETED | non |
| 5 | Delete de S005 | 400 | PARTIAL (reste 600) | oui |

## 6. Où le statut apparaît

| Écran | Ce qu'on y voit |
|---|---|
| **Page du spreadsheet** | Résumé : statut, total reçu, puis *Allocated / Unallocated*, *Over-allocated by* ou *Fully matched* ; tableau des GP (5 par page) ; historique (5 par page) |
| **Liste des spreadsheets** | Colonne statut ; filtre par client, pays, statut et dates ; 10 lignes par page |
| **Tableau de bord** | Panneau *Matching status* : le nombre de spreadsheets par statut. Chaque ligne ouvre la liste filtrée sur ce statut |

## 7. Écrans et routes

| Écran | Route | Rôle |
|---|---|---|
| `spreadsheet/view.html` | `GET /spreadsheets/view/{id}` | Fiche, résumé du rapprochement, GP, panneaux, historique |
| — | `POST /spreadsheets/view/{id}/details` | Ajouter une facture GP |
| `spreadsheet/gp-form.html` | `GET /spreadsheets/view/{id}/details/{detailId}/edit` | Formulaire de modification d'un GP |
| — | `POST /spreadsheets/view/{id}/details/{detailId}/update` | Enregistrer la modification |
| — | `POST /spreadsheets/view/{id}/details/{detailId}/delete` | Supprimer un GP |
| — | `POST /spreadsheets/view/{id}/notes` | Ajouter une note |

## 8. Composants techniques

| Composant | Rôle |
|---|---|
| `SpreadsheetMatchingService` | Calcul des totaux et du statut ; écriture de l'historique ; pagination du tableau des GP et de l'historique |
| `SpreadsheetDetailsService` | Ajout, modification et suppression des GP ; règles d'ajout ; unicité du GP ID |
| `SpreadsheetDetailsController` | Routes `/spreadsheets/view/{id}/...` ; message d'erreur avec lien pour un GP déjà utilisé |
| `SpreadsheetMatchingDto` | Totaux, statut, indicateurs `canAddGp()` et `isOverAllocated()`, couleur de chaque GP |
| `GpAlreadyUsedException` | Porte le spreadsheet qui utilise déjà le GP, pour construire le lien |
| `fragments/matching.html` | Tuiles du résumé, badge de statut, puce colorée du GP ID |

## 9. Scripts de base de données (`database/`)

| Fichier | Rôle |
|---|---|
| `init.sql` | Crée la base `invoice_db`, le login et l'utilisateur `invoice_app` avec leurs droits (à lancer une fois, en administrateur) |
| `table.sql` | Schéma complet, données de référence (devises USD et ZAR, statuts, pays) et données de démonstration |
| `reset.sql` | Supprime tous les spreadsheets et leurs données liées (historique, pièces jointes, GP). **Base de développement uniquement** |
| `006-migration_unique_gp_id.sql` | Pour une base existante : crée le statut NOT RESOLVED et l'index unique sur le GP ID |
| `000` à `005` | Anciennes étapes de création et de migration, remplacées par `table.sql` pour une base neuve |

## 10. Prérequis

La table `spreadsheet_status` doit contenir les quatre statuts `NOT MATCHED`, `PARTIAL`, `NOT RESOLVED` et `COMPLETED`. Sinon le calcul du statut échoue.
