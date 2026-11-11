/*
 * Shared behaviour, loaded by fragments/header.html.
 * Any link or form with a data-confirm attribute asks for confirmation first
 * (every delete in the application uses it).
 */
document.addEventListener("click", function (event) {
    const link = event.target.closest("a[data-confirm]");
    if (link && !window.confirm(link.dataset.confirm)) {
        event.preventDefault();
    }
});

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
    function setup(select) {
        if (select._allOptions) {
            return;
        }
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
    }

    // Remember the choices from the start, so every selection and deselection made before searching is kept.
    document.querySelectorAll("input[data-select-search]").forEach(function (box) {
        const select = document.getElementById(box.dataset.selectSearch);
        if (select) {
            setup(select);
        }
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
        if (!select) {
            return;
        }
        setup(select);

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
 * File chooser of the import page: the label shows the name of the chosen file.
 */
document.addEventListener("change", function (event) {
    const input = event.target.closest(".import-file input[type=file]");
    const label = input && input.parentElement.querySelector("[data-file-name]");
    if (label && input.files.length > 0) {
        label.textContent = input.files[0].name;
    }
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
