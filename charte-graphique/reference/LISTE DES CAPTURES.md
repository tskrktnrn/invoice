# Captures de référence à réaliser

Ces captures complètent la **charte graphique** (`../CHARTE GRAPHIQUE.md`) : elles montrent ce que la charte décrit et
servent de preuve pour les constats de la revue de design (chapitre 17). **Je ne peux pas les prendre moi-même**
(pas d'accès à l'application connectée à la base) : voici où aller, dans quel état, et comment nommer chaque fichier.

**98 captures** en 4 dossiers. Commence par le **lot 1 (★★★, 30 captures)** : il suffit à illustrer toute la
charte. Le lot 2 (★★, 57) la complète ; le lot 3 (★, 11) est optionnel.

## 1. Protocole de capture (à suivre pour toutes)

| Sujet | Règle |
|---|---|
| Données | Charger `database/staging/fictif.sql` : **jamais de données réelles** (clients, comptes, montants) sur une capture |
| Comptes | **admin** sauf indication contraire ; un compte **member** pour E30 et C02 |
| Navigateur | Edge ou Chrome, **zoom 100 %**, thème clair (le seul), langue de l'interface : anglais |
| Largeur | **1440 px** pour E et C, **768 px** et **390 px** pour R (DevTools : `Ctrl+Maj+M`, mode « Responsive », saisir la largeur) |
| Page entière | DevTools : `Ctrl+Maj+P` → « Capture full size screenshot » (sans barre d'adresse ni curseur) |
| Un composant | DevTools : clic droit sur l'élément dans l'onglet Elements → « Capture node screenshot » ; ajouter ~16 px de marge si possible |
| Survol / focus | DevTools : onglet Elements → bouton `:hov` → cocher `:hover` ou `:focus-visible` sur l'élément, puis « Capture node screenshot » |
| Info-bulles natives, listes déroulantes natives, sélecteur de date | Non capturés par DevTools : utiliser `Win+Maj+S` (outil de capture) et cadrer à la main |
| Format | **PNG**, 1x (2x si l'écran est HiDPI : le dire dans le nom, ex. `C01-navbar-admin@2x.png`), pas de compression JPEG |
| Nom | `CODE-slug.png`, minuscules, tirets, **sans espace ni accent** : exactement ceux du tableau ci-dessous |
| Emplacement | Dans le sous-dossier indiqué (`01-ecrans`, `02-composants`, `03-etats`, `04-responsive`) |
| Mise à jour | Une capture est **refaite** quand l'écran change (même nom de fichier) ; la charte renvoie au code (E03, C06…) |

Priorité : ★★★ lot 1 (essentiel) · ★★ lot 2 (utile) · ★ lot 3 (optionnel).

## E - Écrans entiers (bureau, 1440 px) – `reference/01-ecrans/` (30)

| ☐ | Fichier | Prio | Où (URL / rôle) | Préparer | Cadrer | Doit montrer | Charte |
|---|---|---|---|---|---|---|---|
| ☐ | `E01-login.png` | ★★★ | `/login` (déconnecté) | Se déconnecter. | Page entière. | Carte centrée de 420 px, icône d'en-tête, 2 champs, bouton principal pleine largeur. | §15.5 |
| ☐ | `E02-login-erreur.png` | ★★ | `/login?error` | Saisir un mauvais mot de passe. | Page entière. | Message rouge au-dessus des champs. | §8.9 |
| ☐ | `E03-dashboard-mois.png` | ★★★ | `/dashboard` (admin) | Période par défaut (mois en cours). Données de `fictif.sql`. | Page entière, de la barre de navigation au dernier graphique. | 8 KPI sur deux rangées, camembert, barres, colonnes. | §11, §15.4 |
| ☐ | `E04-dashboard-tableaux.png` | ★★ | `/dashboard` | Cliquer « View table » sur les 3 cartes. | Page entière. | Tables jumelles, liens « Open payments », badges de statut. | §11.6 |
| ☐ | `E05-dashboard-periode-vide.png` | ★★ | `/dashboard?from=2030-01-01&to=2030-01-31` | Aucune donnée. | Page entière. | KPI à zéro, « No payment in this period. ». | §11.8 |
| ☐ | `E06-liste-paiements.png` | ★★★ | `/payments` | Aucun filtre, page 1. | Page entière. | En-tête, grille de filtres sur 2 lignes, tableau, pagination. | §8.6, §8.7, §15.1 |
| ☐ | `E07-liste-paiements-filtres.png` | ★★★ | `/payments` | Choisir un client, Status = Partial, Currency = USD, cliquer Filter. | Page entière. | Chips de filtres actifs, compteur de résultats, « Clear all ». | §8.7 |
| ☐ | `E08-liste-paiements-groupe.png` | ★★ | `/payments` | Cliquer la ligne « N linked payments » pour la déplier. | Tableau seulement. | Ligne mère, paiements fils en retrait, chevron pivoté. | §8.6 |
| ☐ | `E09-liste-paiements-liaison.png` | ★★ | `/payments` | Cliquer « Link payments », cocher 2 lignes. | Page entière. | Colonne de cases, bouton « Link (2) », « Cancel », actions grisées. | §8.6, §9 |
| ☐ | `E10-liste-paiements-actions.png` | ★★★ | `/payments` | Faire défiler le tableau vers la droite jusqu'à la colonne Actions. | Carte entière. | Preuve du constat D1 : la colonne Actions n'est visible qu'après défilement horizontal. | §17 (D1) |
| ☐ | `E11-vue-paiement-partial.png` | ★★★ | `/payments/view/{id}` d'un paiement PARTIAL | Filtrer Status = Partial et ouvrir un paiement non lié. | Page entière. | Tuiles de matching, carte Payment, GP invoice links avec total, panneaux, historique. | §15.3 |
| ☐ | `E12-vue-paiement-groupe.png` | ★★ | `/payments/view/{id}` d'un groupe lié | Ouvrir un paiement dont la ligne est « N linked payments ». | Page entière. | Carte « Linked payments » (mère) et paiements dépliables. | §15.3 |
| ☐ | `E13-vue-paiement-not-resolved.png` | ★★ | `/payments/view/{id}` | Filtrer Status = Not resolved et ouvrir un paiement. | Page entière. | Bandeau jaune « Not resolved », tuile « Over-allocated by ». | §8.9 |
| ☐ | `E14-vue-paiement-sans-invoice.png` | ★★ | `/payments/view/{id}` | Cocher « Without invoice amount » et ouvrir un paiement. | Page entière. | Bandeau « Matching blocked », tuile « No invoice amount yet ». | §8.9 |
| ☐ | `E15-formulaire-paiement-nouveau.png` | ★★★ | `/payments/new` | Aucune saisie. | Page entière. | Grille de formulaire, `*`, « Optional », montant + devise, indice, fichier. | §8.8, §15.2 |
| ☐ | `E16-formulaire-paiement-edition.png` | ★★ | `/payments/edit/{id}` d'un paiement importé | Ouvrir « Edit payment » d'un paiement sans client. | Page entière. | Client facultatif (« Optional »), valeurs préremplies. | §8.8 |
| ☐ | `E17-formulaire-paiement-erreur.png` | ★★ | `/payments/new` après refus serveur | Saisir un invoice amount sans devise, joindre un fichier, Save. | Page entière. | Message rouge au-dessus des champs, saisie conservée. | §8.9 |
| ☐ | `E18-import-vide.png` | ★★ | `/payments/import` | Aucun fichier choisi. | Page entière. | Sélecteur de fichier, boutons inactifs, tableaux des colonnes attendues. | §8.16 |
| ☐ | `E19-import-apercu.png` | ★★ | `/payments/import` | Choisir un CSV avec une ligne ignorée, cliquer Preview. | Page entière. | Aperçu des lignes du fichier, ligne IGNORED, deux boutons Import. | §8.16 |
| ☐ | `E20-liste-gp.png` | ★★★ | `/gp-invoices` (admin) | Avoir des GP en attente, validées, liées et libres. | Page entière. | Filtres sur une ligne, badges, boutons Edit / Validate / Delete (dont un grisé). | §8.6 |
| ☐ | `E21-formulaire-gp-valide.png` | ★★ | `/gp-invoices/edit/{id}` d'une GP validée et liée | Ouvrir « Edit » depuis la liste. | Page entière. | Bandeaux jaune (payment concerné) et bleu (repasse en attente), historique. | §8.9 |
| ☐ | `E22-liste-clients.png` | ★★ | `/clients` | Aucun filtre. | Page entière. | Liste avec Client, CID, pays en texte simple, et un bloc de clients liés (fond teinté, barre d'accent). | §8.6 |
| ☐ | `E23-formulaire-client.png` | ★ | `/clients/new` | Aucune saisie. | Page entière. | Formulaire court, placeholders de sémantique. | §8.8 |
| ☐ | `E24-liste-devises.png` | ★ | `/currencies` | Aucun filtre. | Page entière. | USD sans Edit / Delete. | §8.6 |
| ☐ | `E25-liste-utilisateurs.png` | ★★ | `/users` (admin) | Aucun filtre. | Page entière. | Statuts ACTIVE / INACTIVE, bouton Activate / Deactivate. | §8.6 |
| ☐ | `E26-formulaire-utilisateur.png` | ★ | `/users/new` (admin) | Aucune saisie. | Page entière. | Rôle, statut, mots de passe. | §8.8 |
| ☐ | `E27-audit.png` | ★★ | `/audit-logs` (admin) | Cliquer « + » sur deux lignes. | Page entière. | Filtres, badges SUCCESS / FAILURE, lignes dépliées sous leur ligne. | §8.17 |
| ☐ | `E28-mot-de-passe.png` | ★ | `/account/password` | Aucune saisie. | Page entière. | Formulaire étroit. | §8.8 |
| ☐ | `E29-erreur-404.png` | ★★ | `/payments/view/999999` | Aucune. | Page entière. | Page d'erreur avec la raison (« … not found: it does not exist … »). | §8.14 |
| ☐ | `E30-erreur-403.png` | ★★ | `/users` en tant que MEMBER | Se connecter avec un compte member. | Page entière. | Page « Access denied ». | §8.14 |

## C - Composants (découpes) – `reference/02-composants/` (44)

| ☐ | Fichier | Prio | Où (URL / rôle) | Préparer | Cadrer | Doit montrer | Charte |
|---|---|---|---|---|---|---|---|
| ☐ | `C01-navbar-admin.png` | ★★★ | Haut de n'importe quelle page (admin) | Aucune. | Barre de navigation entière. | Logo, 6 liens, zone utilisateur et ses 2 boutons contour. | §8.1 |
| ☐ | `C02-navbar-membre.png` | ★ | Haut de n'importe quelle page (member) | Se connecter en member. | Barre de navigation entière. | Sans « Users » ni « Audit logs ». | §8.1 |
| ☐ | `C03-en-tete-page.png` | ★★★ | `/payments` | Aucune. | Du fil d'Ariane aux boutons d'en-tête. | Fil d'Ariane, titre + icône, description, boutons « Import » et « New payment ». | §8.2 |
| ☐ | `C04-kpi-tuile-aide.png` | ★★★ | `/dashboard` | Survoler l'icône ⓘ de « Allocated ». | Une tuile (capture système Win+Maj+S pour inclure l'info-bulle). | Libellé, valeur, légende, info-bulle d'explication. | §8.13 |
| ☐ | `C05-kpi-grille.png` | ★★ | `/dashboard` | Aucune. | Les deux rangées de KPI. | Grille 4 colonnes, hauteurs égales, liens « Open payments ». | §8.13 |
| ☐ | `C06-graphique-camembert.png` | ★★★ | `/dashboard` | Survoler une part. | Carte « Matching status ». | Couleurs de statut, légende à droite, info-bulle (nombre + %). | §11.3 |
| ☐ | `C07-graphique-barres.png` | ★★ | `/dashboard` | Survoler une barre. | Carte « Top clients ». | Barres fines horizontales, axe, note « no client yet ». | §11.3 |
| ☐ | `C08-graphique-colonnes.png` | ★★ | `/dashboard` | Aucune. | Carte « Payments per … ». | Colonnes, grille, jours sans paiement. | §11.3 |
| ☐ | `C09-tableau-jumeau.png` | ★★ | `/dashboard` | Cliquer « View table » sur « Matching status ». | Carte entière. | Table avec badges, part en %, « Open payments », bouton « View chart ». | §11.6 |
| ☐ | `C10-periode-dashboard.png` | ★★ | `/dashboard` | Aucune. | Carte de période. | Raccourcis (actif teinté), dates, bouton Filter. | §11.2 |
| ☐ | `C11-filtres-paiements.png` | ★★★ | `/payments` | Aucun filtre. | Formulaire de filtres entier. | Grille 4 colonnes sur 2 lignes, pastilles sous Status et Currency, boutons sous les dates. | §8.7 |
| ☐ | `C12-pastilles-bascule.png` | ★★★ | `/payments` | Activer « Without client » seulement. | Les trois pastilles côte à côte. | Une pastille inactive et une active (teinte + coche). | §8.5 |
| ☐ | `C13-chips-filtres-actifs.png` | ★★★ | `/payments` | Activer 3 filtres. | Barre de résumé. | Compteur, chips avec ×, « Clear all ». | §8.7 |
| ☐ | `C14-tableau-entete-tri.png` | ★★ | `/payments` | Cliquer deux fois l'en-tête « Amount received ». | En-tête du tableau. | Flèches ⇅ discrètes et flèche active (▲ / ▼). | §8.6 |
| ☐ | `C15-colonnes-montants.png` | ★★★ | `/payments` | Choisir des lignes avec et sans invoice amount. | Colonnes Amount received / Invoice amount / WHT. | Alignement à droite, badges de devise de même largeur, « None » en italique. | §10.1 |
| ☐ | `C16-badges-statut-paiement.png` | ★★★ | `/payments` | Filtrer successivement les 5 statuts et composer la planche (ou photographier l'historique d'un paiement). | Les 5 badges alignés. | NOT MATCHED, PENDING GP VALIDATION, PARTIAL, NOT RESOLVED, COMPLETED. | §3.5 |
| ☐ | `C17-badges-statut-autres.png` | ★★ | `/gp-invoices`, `/users`, `/audit-logs` | Composer la planche. | PENDING / VALIDATED, ACTIVE / INACTIVE, SUCCESS / FAILURE. | Mêmes formes, couleurs par sens. | §3.5 |
| ☐ | `C18-puces-gp.png` | ★★ | `/payments/view/{id}` avec 3 GP | Ouvrir un paiement avec plusieurs GP liées. | Colonne « GP invoice ». | Puces GP en alternance bleu / encre. | §3.6 |
| ☐ | `C19-tuiles-matching.png` | ★★★ | `/payments/view/{id}` | Aucune. | Carte « Matching ». | Status, Invoice total, Allocated, Unallocated. | §8.13 |
| ☐ | `C20-liste-cle-valeur.png` | ★★ | `/payments/view/{id}` | Aucune. | Carte « Payment ». | Liste libellé / valeur (constat D7 : grand écart à 1440 px). | §8.3, §17 (D7) |
| ☐ | `C21-boutons-action.png` | ★★★ | `/gp-invoices` (admin) | Avoir une GP liée (Delete grisé). | Colonne Actions de 3 lignes. | Boutons 128 x 32 px, icône + libellé, un bouton désactivé. | §8.4 |
| ☐ | `C22-boutons-en-tete.png` | ★★ | `/payments` | Survoler « New payment » pour une 2e capture. | Zone des boutons d'en-tête. | Boutons contour, survol plein. | §8.4 |
| ☐ | `C23-boutons-formulaire.png` | ★★ | `/payments/new` | Aucune. | Pied de formulaire. | « Cancel » contour, « Save » plein. | §8.4 |
| ☐ | `C24-champs-formulaire.png` | ★★★ | `/payments/new` | Aucune. | Les 3 champs Amount received / Invoice amount / WHT et l'indice. | Libellés avec `*` et « Optional », input-group montant + devise, texte d'aide. | §8.8 |
| ☐ | `C25-recherche-gp-ouverte.png` | ★★★ | `/payments/view/{id}` | Ouvrir « Link a GP invoice », taper « S0 » dans la barre. | Panneau « Link a GP invoice ». | Suggestions sous la barre, élément survolé teinté. | §8.15 |
| ☐ | `C26-recherche-gp-choix.png` | ★★★ | `/payments/view/{id}` | Cliquer une suggestion. | Panneau « Link a GP invoice ». | La GP choisie est affichée dans la barre elle-même. | §8.15 |
| ☐ | `C27-selection-multiple.png` | ★★ | `/payments` | Choisir 2 clients dans la liste. | Colonne Clients. | Barre de recherche + liste à sélection multiple. | §8.7, §17 (D8) |
| ☐ | `C28-selecteur-fichier.png` | ★★ | `/payments/import` et `/payments/new` | Deux captures côte à côte. | Les deux sélecteurs. | Sélecteur stylé (import) et champ natif (formulaire) : constat D9. | §8.16, §17 (D9) |
| ☐ | `C29-panneaux-depliables.png` | ★★ | `/payments/view/{id}` | Ouvrir « Link a GP invoice », laisser « New note » fermé. | Les deux panneaux. | Un ouvert (chevron vers le haut), un fermé. | §8.11 |
| ☐ | `C30-pagination.png` | ★★ | `/payments` | Page 2. | Pied de carte. | « Showing … of … », Previous (actif), Page x of y, Next. | §8.12 |
| ☐ | `C31-popup-suppression.png` | ★★★ | `/payments` | Cliquer « Delete » sur un paiement non lié. | Popup + fond assombri. | Titre = libellé du bouton, conséquence, bouton rouge, Cancel. | §8.10 |
| ☐ | `C32-popup-validation.png` | ★★ | `/gp-invoices` (admin) | Cliquer « Validate ». | Popup + fond assombri. | Même popup avec un bouton principal (non rouge). | §8.10 |
| ☐ | `C33-popup-nouvelle-gp.png` | ★★ | `/payments/view/{id}` | Cliquer « New GP invoice ». | Popup + fond assombri. | Popup formulaire de 640 px. | §8.10 |
| ☐ | `C34-popup-liaison.png` | ★★ | `/payments` | Mode liaison : cocher 2 paiements de groupes différents, « Link (2) ». | Popup + fond assombri. | Aperçu du groupe, bandeau jaune de fusion. | §8.10 |
| ☐ | `C35-message-succes.png` | ★★★ | Après une création | Créer un client. | Message + début de page. | Message vert (bordure, teinte, icône), texte encre. | §8.9 |
| ☐ | `C36-message-erreur.png` | ★★★ | `/clients` | Supprimer un client qui a des paiements. | Message + début de page. | Message rouge « … cannot be deleted: … ». | §8.9 |
| ☐ | `C37-message-erreur-lien.png` | ★★ | `/payments/view/{id}` | Lier une GP déjà utilisée par un autre paiement. | Message. | Erreur avec lien « Open … » vers le paiement. | §8.9 |
| ☐ | `C38-bandeau-avertissement.png` | ★★ | `/payments/view/{id}` NOT RESOLVED | Voir E13. | Bandeau. | Bandeau jaune. | §8.9 |
| ☐ | `C39-bandeau-info.png` | ★★ | `/gp-invoices/edit/{id}` d'une GP validée | Voir E21. | Bandeau. | Bandeau bleu. | §8.9 |
| ☐ | `C40-erreur-champ.png` | ★★ | `/users/new` | Saisir un email déjà utilisé, Save. | Champ concerné. | Texte sous le champ (constat D5 : pas de signal visuel fort). | §8.8, §17 (D5) |
| ☐ | `C41-etat-vide.png` | ★★ | `/clients?name=zzzz` | Filtrer sur un nom inexistant. | Carte. | Icône 2.2rem, titre, texte, centré. | §8.14 |
| ☐ | `C42-ligne-audit-detail.png` | ★★ | `/audit-logs` | Cliquer « + ». | Deux lignes. | Ligne teintée avec barre d'accent et détail dessous. | §8.17 |
| ☐ | `C43-logo-navbar.png` | ★★ | Haut de n'importe quelle page | Zoom navigateur 200 %. | Logo seul. | Netteté, marges, fond `#313030`. | §2.1 |
| ☐ | `C44-ligne-total.png` | ★ | `/payments/view/{id}` | Aucune. | Bas du tableau « GP invoice links ». | Ligne « Total » en gras sur fond `#F3F3F3`. | §8.6 |

## S - États (survol, focus, désactivé, tronqué…) – `reference/03-etats/` (14)

| ☐ | Fichier | Prio | Où (URL / rôle) | Préparer | Cadrer | Doit montrer | Charte |
|---|---|---|---|---|---|---|---|
| ☐ | `S01-survol-ligne.png` | ★★★ | `/payments` | Survoler une ligne (outil : DevTools > `:hov` > `:hover` sur le `<tr>`). | Une ligne entière. | Teinte `accent-tint` et barre d'accent à gauche, jusqu'à la colonne Actions. | §9.1 |
| ☐ | `S02-survol-bouton-new.png` | ★★ | `/payments` | Survoler « New payment ». | Bouton. | Remplissage accent, texte blanc. | §9.1 |
| ☐ | `S03-survol-bouton-principal.png` | ★★ | `/payments` | Survoler « Filter ». | Bouton. | Remplissage encre. | §9.1 |
| ☐ | `S04-focus-champ.png` | ★★★ | `/payments/new` | Cliquer dans « Description » (anneau de focus). | Champ + libellé. | Anneau 3 px à 18 % (constat D3 : quasi invisible). | §9.2, §17 (D3) |
| ☐ | `S05-focus-clavier.png` | ★★★ | `/payments` | Naviguer à la touche Tab sur un bouton, une pastille, un en-tête triable. | 3 captures côte à côte. | Indicateur de focus de chaque composant. | §9.2, §13 |
| ☐ | `S06-bouton-desactive.png` | ★★ | `/gp-invoices` | Avoir une GP liée. | Bouton « Delete » grisé. | Opacité 45 %, aucune interaction. | §9.1 |
| ☐ | `S07-description-tronquee.png` | ★★ | `/payments` | Une description de plus de 40 caractères, survol. | Cellule + info-bulle (capture système). | « … » et info-bulle du texte complet. | §10.4 |
| ☐ | `S08-selection-multiple-active.png` | ★★ | `/payments` | Sélectionner une option dans « Clients ». | Liste. | Couleur de sélection native (constat D8). | §17 (D8) |
| ☐ | `S09-graphique-infobulle.png` | ★★ | `/dashboard` | Survoler une barre de « Top clients ». | Carte. | Info-bulle encre : nombre, %, « Click to open the payments ». | §11.5 |
| ☐ | `S10-recherche-gp-fleches.png` | ★★ | `/payments/view/{id}` | Taper « S » puis flèche bas. | Barre + suggestions. | Élément actif teinté. | §8.15 |
| ☐ | `S11-import-bouton-inactif.png` | ★★ | `/payments/import` | Aucun fichier choisi. | Zone d'envoi. | Boutons Preview / Import grisés. | §8.16 |
| ☐ | `S12-lien-open-survol.png` | ★ | `/dashboard` | Survoler « Open payments ». | Lien. | Texte encre souligné. | §9.1 |
| ☐ | `S13-champ-invalide-navigateur.png` | ★ | `/payments/new` | Cliquer Save sans description. | Champ + bulle du navigateur (capture système). | Validation native. | §13 |
| ☐ | `S14-mode-liaison-bouton.png` | ★ | `/payments` | Mode liaison avec 1 seul paiement coché. | Boutons de filtre. | « Link (1) » désactivé. | §9.1 |

## R - Responsive (390 px et 768 px) – `reference/04-responsive/` (10)

| ☐ | Fichier | Prio | Où (URL / rôle) | Préparer | Cadrer | Doit montrer | Charte |
|---|---|---|---|---|---|---|---|
| ☐ | `R01-dashboard-768.png` | ★★ | `/dashboard` | Largeur 768 px. | Page entière. | KPI sur 2 colonnes, cartes empilées. | §14 |
| ☐ | `R02-dashboard-390.png` | ★★★ | `/dashboard` | Largeur 390 px. | Page entière. | KPI sur 1 colonne, période empilée. | §14 |
| ☐ | `R03-liste-paiements-768.png` | ★★ | `/payments` | Largeur 768 px. | Page entière. | Filtres en grille, tableau qui défile. | §14 |
| ☐ | `R04-liste-paiements-390.png` | ★★★ | `/payments` | Largeur 390 px. | Page entière. | Filtres empilés, boutons d'en-tête, tableau qui défile. | §14 |
| ☐ | `R05-vue-paiement-390.png` | ★★ | `/payments/view/{id}` | Largeur 390 px. | Page entière. | Tuiles empilées, tableaux qui défilent. | §14 |
| ☐ | `R06-formulaire-paiement-390.png` | ★★ | `/payments/new` | Largeur 390 px. | Page entière. | Champs empilés, pied inversé. | §14 |
| ☐ | `R07-login-390.png` | ★ | `/login` | Largeur 390 px. | Page entière. | Carte pleine largeur. | §14 |
| ☐ | `R08-navbar-390.png` | ★★ | Haut de page | Largeur 390 px. | Barre de navigation. | Liens et boutons qui passent à la ligne. | §14 |
| ☐ | `R09-popup-confirmation-390.png` | ★ | `/payments` | Largeur 390 px, cliquer « Delete ». | Popup. | Popup `min(480px, 100vw - 32px)`. | §14 |
| ☐ | `R10-filtres-390.png` | ★★ | `/payments` | Largeur 390 px. | Formulaire de filtres. | Pastilles et boutons empilés. | §14 |

## Après les captures

1. Vérifier : aucun nom client réel, aucune donnée sensible, lisibilité à 100 % de zoom, fond de page `#F3F3F3`.
2. Dire à l'assistant « les captures sont prêtes » : il les **relie dans la charte** (images insérées aux chapitres
   indiqués dans la dernière colonne) et dans `DOCUMENTATION.docx` (30 emplacements de captures utilisateur, à part).
3. Les captures E10, S04 et S05 servent de **preuves** aux constats D1 (colonne Actions hors cadre) et D3 (focus peu visible).
