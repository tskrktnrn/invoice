/*
 * Shared behaviour, loaded by fragments/header.html.
 * A form with a data-confirm attribute asks for confirmation first (every delete in the application uses it).
 */
document.addEventListener("submit", function (event) {
    const form = event.target.closest("form[data-confirm]");
    if (form && !window.confirm(form.dataset.confirm)) {
        event.preventDefault();
    }
});

/*
 * Searchable select: <input data-select-search="selectId"> filters the options of that select while typing.
 * The options that are already selected always stay visible, so typing never loses a choice
 * (works for single and multiple selects, and the search box itself is never submitted).
 */
(function () {
    // Remember every option from the start, so every selection and deselection made before searching is kept.
    document.querySelectorAll("input[data-select-search]").forEach(function (box) {
        const select = document.getElementById(box.dataset.selectSearch);
        select._allOptions = Array.from(select.options).map(function (option) {
            return { value: option.value, text: option.textContent, selected: option.selected };
        });
        select.addEventListener("change", function () {
            const chosen = new Set(Array.from(select.selectedOptions).map(function (option) {
                return option.value;
            }));
            const shown = new Set(Array.from(select.options).map(function (option) {
                return option.value;
            }));
            select._allOptions.forEach(function (option) {
                if (shown.has(option.value)) {
                    option.selected = chosen.has(option.value);
                }
            });
        });
    });

    // Multiple select: a click toggles the option (click again to deselect), no Ctrl needed.
    document.addEventListener("mousedown", function (event) {
        const option = event.target;
        if (option.tagName !== "OPTION" || !option.parentElement.multiple) {
            return;
        }
        event.preventDefault();
        option.selected = !option.selected;
        option.parentElement.focus();
        option.parentElement.dispatchEvent(new Event("change", { bubbles: true }));
    });

    document.addEventListener("input", function (event) {
        const box = event.target.closest("input[data-select-search]");
        if (!box) {
            return;
        }
        const select = document.getElementById(box.dataset.selectSearch);
        const term = box.value.trim().toLowerCase();
        select.innerHTML = "";
        select._allOptions.forEach(function (option) {
            const placeholder = option.value === "";
            if (placeholder || option.selected || option.text.toLowerCase().includes(term)) {
                select.add(new Option(option.text, option.value, false, option.selected));
            }
        });
    });
})();

/*
 * Import page: the label shows the name of the chosen file, and the Import button can be clicked once a file
 * is chosen (or while a previewed file waits: data-import="previewed").
 */
document.addEventListener("change", function (event) {
    const input = event.target.closest(".import-file input[type=file]");
    if (!input) {
        return;
    }
    const chosen = input.files.length > 0;
    if (chosen) {
        input.parentElement.querySelector("[data-file-name]").textContent = input.files[0].name;
    }
    const importButton = input.form.querySelector("[data-import]");
    importButton.disabled = !chosen && importButton.dataset.import !== "previewed";
});

/*
 * Dialogs (native <dialog>): [data-dialog-open="id"] opens that dialog, [data-dialog-close] closes the one it is in.
 */
document.addEventListener("click", function (event) {
    const opener = event.target.closest("[data-dialog-open]");
    if (opener) {
        document.getElementById(opener.dataset.dialogOpen).showModal();
    }
    const closer = event.target.closest("[data-dialog-close]");
    if (closer) {
        closer.closest("dialog").close();
    }
});

/*
 * Payment view, "New GP invoice" dialog: the GP invoice is created without leaving the page, then added to the list
 * of the link form and selected (data-quick-gp = id of that list). A refused value shows its message in the dialog.
 */
document.addEventListener("submit", async function (event) {
    const form = event.target.closest("form[data-quick-gp]");
    if (!form) {
        return;
    }
    event.preventDefault();
    const errorBox = form.querySelector("[data-error]");
    let created = null;
    let message = "The GP invoice could not be created";
    try {
        const response = await fetch(form.action, { method: "POST", body: new URLSearchParams(new FormData(form)) });
        const data = await response.json();
        if (response.ok) {
            created = data;
        } else {
            message = data.error;
        }
    } catch (error) {
        // Not JSON (session expired, server error): the generic message is shown.
    }
    if (!created) {
        errorBox.querySelector("span").textContent = message;
        errorBox.hidden = false;
        return;
    }
    document.getElementById(form.dataset.quickGp).add(new Option(created.label, created.id, true, true));
    errorBox.hidden = true;
    form.reset();
    form.closest("dialog").close();
});

/*
 * Payment list: a click on a row opens the payment (not while choosing payments to link). Links, buttons and forms
 * of the row keep their own action.
 */
document.addEventListener("click", function (event) {
    const row = event.target.closest("tr[data-href]");
    if (!row || row.closest(".is-linking") || event.target.closest("a, button, form, input, select, label")) {
        return;
    }
    window.location.href = row.dataset.href;
});

/*
 * Payment list: a click on the row of linked payments unfolds (or folds) its payments.
 */
document.addEventListener("click", function (event) {
    const mother = event.target.closest("tr[data-group-toggle]");
    if (!mother || event.target.closest("a, button, form, input, label")) {
        return;
    }
    const open = mother.classList.toggle("is-open");
    document.querySelectorAll('tr[data-group-child="' + mother.dataset.groupToggle + '"]').forEach(function (row) {
        row.hidden = !open;
    });
});

/*
 * Payment list, linking: "Link payments" shows a check box on every row (linked payments have one for their group);
 * the row actions wait. The choice is kept while filtering and changing page (session storage of the tab).
 * "Link (N)" opens the confirmation dialog, filled by the server with the group the payments will make.
 */
(function () {
    const table = document.querySelector("[data-link-table]");
    if (!table) {
        return;
    }
    const MODE = "payments.linking";
    const CHOSEN = "payments.linkChosen";
    function read(key) {
        try {
            return sessionStorage.getItem(key);
        } catch (error) {
            return null;
        }
    }
    function write(key, value) {
        try {
            if (value === null) {
                sessionStorage.removeItem(key);
            } else {
                sessionStorage.setItem(key, value);
            }
        } catch (error) {
            // Storage refused: the choice lasts for this page only.
        }
    }

    const start = document.querySelector("[data-link-start]");
    const open = document.querySelector("[data-link-open]");
    const cancel = document.querySelector("[data-link-cancel]");
    const count = document.querySelector("[data-link-count]");
    const dialog = document.getElementById("link-dialog");
    const form = dialog.querySelector("[data-link-form]");
    const preview = form.querySelector("[data-link-preview]");
    const submit = form.querySelector("[data-link-submit]");
    let chosen = new Set(JSON.parse(read(CHOSEN) || "[]"));

    function refreshCount() {
        count.textContent = chosen.size;
        open.disabled = chosen.size < 2;
    }
    function show(linking) {
        table.classList.toggle("is-linking", linking);
        start.hidden = linking;
        open.hidden = !linking;
        cancel.hidden = !linking;
        table.querySelectorAll(".select-cell input").forEach(function (box) {
            box.checked = chosen.has(box.value);
        });
        refreshCount();
    }
    function stop() {
        write(MODE, null);
        write(CHOSEN, null);
        chosen = new Set();
    }

    start.addEventListener("click", function () {
        write(MODE, "on");
        show(true);
    });
    cancel.addEventListener("click", function () {
        stop();
        show(false);
    });
    table.addEventListener("change", function (event) {
        const box = event.target.closest(".select-cell input");
        if (!box) {
            return;
        }
        if (box.checked) {
            chosen.add(box.value);
        } else {
            chosen.delete(box.value);
        }
        write(CHOSEN, JSON.stringify(Array.from(chosen)));
        refreshCount();
    });
    open.addEventListener("click", async function () {
        form.querySelectorAll("input[name=ids]").forEach(function (input) {
            input.remove();
        });
        chosen.forEach(function (id) {
            const input = document.createElement("input");
            input.type = "hidden";
            input.name = "ids";
            input.value = id;
            form.append(input);
        });
        preview.textContent = "Loading...";
        submit.disabled = true;
        dialog.showModal();
        try {
            const query = new URLSearchParams(Array.from(chosen).map(function (id) {
                return ["ids", id];
            }));
            const response = await fetch(table.dataset.previewUrl + "?" + query);
            if (!response.ok || response.redirected) {
                throw new Error("preview");
            }
            preview.innerHTML = await response.text();
            submit.disabled = preview.querySelector("[data-link-error]") !== null;
        } catch (error) {
            preview.textContent = "The preview could not be loaded: reload the page and try again.";
        }
    });
    // Confirmed: the choice is done.
    form.addEventListener("submit", stop);

    show(read(MODE) === "on");
})();
