package sa.datamine.invoice.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/**
 * Form of the user edit screen: the status only, with a note for the history. Name, email and role come from
 * Microsoft Entra ID at each sign-in: shown read-only, never sent by the form.
 */
@Getter
@Setter
public class UserFormDto {

    private Integer idUser;

    /** Active or Inactive. Only an active user can sign in. */
    @NotNull(message = "Status is required.")
    private Integer statusId;

    /** Saved in the history of the user together with a change of status. */
    @Size(max = 1000, message = "Note cannot exceed 1000 characters.")
    private String note;
}
