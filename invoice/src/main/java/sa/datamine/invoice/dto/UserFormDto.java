package sa.datamine.invoice.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/**
 * Form of the user management screen, used to register a user and to edit one.
 * The password is only part of the registration: afterwards only its owner changes it.
 */
@Getter
@Setter
public class UserFormDto {

    private Integer idUser;

    @NotBlank(message = "Name is required.")
    @Size(max = 150, message = "Name cannot exceed 150 characters.")
    private String name;

    @NotBlank(message = "Email is required.")
    @Email(message = "Email must be a valid address, like name@company.com.")
    @Size(max = 255, message = "Email cannot exceed 255 characters.")
    private String email;

    @NotNull(message = "Role is required.")
    private Integer roleId;

    /** Active (default) or Inactive. Only an active user can log in. */
    @NotNull(message = "Status is required.")
    private Integer statusId;

    /** Saved in the history of the user together with a change of status. */
    @Size(max = 1000, message = "Note cannot exceed 1000 characters.")
    private String note;

    /** Registration only. Checked by AppUserService.checkNewPassword (12 to 72 characters, typed twice). */
    private String password;

    private String confirmPassword;

    /** True while registering a new user (no id yet). */
    public boolean isCreation() {
        return idUser == null;
    }
}
