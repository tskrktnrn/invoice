/*
 * Money history of the payment view (payment/view.html, table[data-money-history]).
 *
 * Each row carries data-date (yyyy-MM-dd), data-kind (debit = a payment, money received from the bank; credit = a
 * GP invoice), data-amount (plain number) and data-currency. The rows are sorted by date (debits first on the same
 * day, then the order of the page), and the net amount after each row is written: debits minus credits so far (the
 * Net Amount of GP), in the currency of the row. There is no exchange rate
 * yet, so each currency has its own net and its own total row in the footer; amounts of two currencies never add up.
 * A positive net means money received not allocated yet; a negative one, more invoiced in GP than received.
 */
(function () {
    const table = document.querySelector("table[data-money-history]");
    if (!table) {
        return;
    }
    const body = table.tBodies[0];
    const footer = table.querySelector("tfoot[data-money-totals]");

    // Amounts in cents (integers): no rounding drift when many lines are added up.
    function cents(value) {
        const [whole, fraction = ""] = String(value).split(".");
        const sign = whole.startsWith("-") ? -1 : 1;
        return sign * (Math.abs(parseInt(whole, 10)) * 100 + parseInt((fraction + "00").slice(0, 2), 10));
    }

    const format = new Intl.NumberFormat("en-US", { minimumFractionDigits: 2, maximumFractionDigits: 2 });

    /** The amount as the page writes it: "1,250.50" and its currency badge; red when negative. */
    function money(amountInCents, currency, signed) {
        const box = document.createElement("div");
        box.className = "money";
        const amount = document.createElement("span");
        amount.className = "amount";
        // A negative net (more invoiced in GP than received) is the one to look at.
        if (signed && amountInCents < 0) {
            amount.classList.add("is-negative");
        }
        amount.textContent = format.format(amountInCents / 100);
        const badge = document.createElement("span");
        badge.className = "currency-badge";
        badge.textContent = currency;
        box.append(amount, badge);
        return box;
    }

    const rows = Array.from(body.rows).map(function (row, index) {
        return { row: row, index: index };
    });
    rows.sort(function (a, b) {
        const byDate = a.row.dataset.date.localeCompare(b.row.dataset.date);
        if (byDate !== 0) {
            return byDate;
        }
        const byKind = (a.row.dataset.kind === "debit" ? 0 : 1) - (b.row.dataset.kind === "debit" ? 0 : 1);
        return byKind !== 0 ? byKind : a.index - b.index;
    });

    // Per currency, in the order they first appear: total debit, total credit, net so far.
    const totals = new Map();
    rows.forEach(function (entry) {
        const row = entry.row;
        const currency = row.dataset.currency;
        if (!totals.has(currency)) {
            totals.set(currency, { debit: 0, credit: 0 });
        }
        const total = totals.get(currency);
        total[row.dataset.kind === "credit" ? "credit" : "debit"] += cents(row.dataset.amount);
        row.querySelector("[data-net]").replaceChildren(money(total.debit - total.credit, currency, true));
        body.append(row);
    });

    totals.forEach(function (total, currency) {
        const row = footer.insertRow();
        const label = row.insertCell();
        label.colSpan = 3;
        label.textContent = totals.size > 1 ? "Total " + currency : "Total";
        [total.debit, total.credit].forEach(function (amount) {
            const cell = row.insertCell();
            cell.className = "num";
            cell.append(money(amount, currency, false));
        });
        const net = row.insertCell();
        net.className = "num";
        net.append(money(total.debit - total.credit, currency, true));
    });
})();
