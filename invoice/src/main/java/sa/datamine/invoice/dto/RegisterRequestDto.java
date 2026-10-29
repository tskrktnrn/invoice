package sa.datamine.invoice.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class RegisterRequestDto {

    @NotBlank(message = "Name is required")
    @Size(max = 150, message = "150 characters maximum")
    private String name;

    @NotBlank(message = "Email is required")
    @Email(message = "Email invalid")
    @Size(max = 255, message = "255 characters maximum")
    private String email;

    @NotNull(message = "Role is required")
    private Integer roleId;   

    // 72 = limite de BCrypt(octets)
    @NotBlank(message = "Password is required")
    @Size(min = 8, max = 72, message = "Between 8 and 72 characters")
    private String password;

    @NotBlank(message = "Please confirm your password")
    private String confirmPassword;

    public boolean isPasswordConfirmed() {
        return password != null && password.equals(confirmPassword);
    }
}
