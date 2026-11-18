package sa.datamine.invoice.dto;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Getter;

/** What linking the chosen clients will do, shown for confirmation before anything is saved. */
@Getter
@AllArgsConstructor
public class ClientLinkPlanDto {

    /** The group as it will be. */
    private final ClientGroupDto group;

    /** Groups of linked clients involved: one = the others join it; several = they are merged under a new link. */
    private final List<ClientGroupDto> existingGroups;

    /** Why linking is refused; null when it can be done. */
    private final String error;

    public boolean isMerging() {
        return existingGroups.size() > 1;
    }
}
