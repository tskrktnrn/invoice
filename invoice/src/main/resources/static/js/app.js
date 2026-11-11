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
 * Payment list: a click on a row opens the payment. Links, buttons and forms of the row keep their own action.
 */
document.addEventListener("click", function (event) {
    const row = event.target.closest("tr[data-href]");
    if (!row || event.target.closest("a, button, form, input, select, label")) {
        return;
    }
    window.location.href = row.dataset.href;
});
