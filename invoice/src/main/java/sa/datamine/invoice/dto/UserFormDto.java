package sa.datamine.invoice.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/**
 * Form of the user management screen, used to register a user and to edit one.
 * When editing, a blank password means "keep the current password".
 */
@Getter
@Setter
public class UserFormDto {

    private Integer idUser;

    @NotBlank(message = "Name is required")
    @Size(max = 150, message = "150 characters maximum")
    private String name;

    @NotBlank(message = "Email is required")
    @Email(message = "Email invalid")
    @Size(max = 255, message = "255 characters maximum")
    private String email;

    @NotNull(message = "Role is required")
    private Integer roleId;

    /** Active (default) or Inactive. Only an active user can log in. */
    @NotNull(message = "Status is required")
    private Integer statusId;

    /** Saved in the history of the user together with a change of status. */
    @Size(max = 1000, message = "1000 characters maximum")
    private String note;

    /** Required when registering, optional when editing. Checked by the controller (8 to 72 characters). */
    private String password;

    private String confirmPassword;

    /** True while registering a new user (no id yet). */
    public boolean isCreation() {
        return idUser == null;
    }

    public boolean hasPassword() {
        return password != null && !password.isBlank();
    }
}
