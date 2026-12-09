package sa.datamine.invoice.repository;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import sa.datamine.invoice.entity.AppUser;

public interface AppUserRepository extends JpaRepository<AppUser, Integer> {

    /** The account linked to an Entra ID object id (sign-in). */
    @EntityGraph(attributePaths = {"role", "userStatus"})
    Optional<AppUser> findByEntraObjectId(String entraObjectId);

    /** An account created before Entra ID, not linked yet: linked at its first sign-in, by its email. */
    @EntityGraph(attributePaths = {"role", "userStatus"})
    Optional<AppUser> findByEmailAndEntraObjectIdIsNull(String email);

    /** A user with the role loaded in the same query, for the edit form. */
    @EntityGraph(attributePaths = {"role", "userStatus"})
    Optional<AppUser> findWithRoleByIdUser(Integer idUser);

    /**
     * Filter of the user list: no pattern = every user; otherwise a user matches when its name
     * OR its email matches (a null pattern, from an empty search bar, never matches).
     * The status (null = any status) applies on top. Patterns come from PageSupport.containsPattern.
     */
    String SEARCH_FILTER = """
            where ((:namePattern is null and :emailPattern is null)
                   or lower(u.name) like :namePattern escape '!'
                   or lower(u.email) like :emailPattern escape '!')
              and (:statusId is null or u.userStatus.idUserStatus = :statusId)
            """;

    /** One page of the users that match the search (role and status loaded in the same query), alphabetical. */
    @EntityGraph(attributePaths = {"role", "userStatus"})
    @Query(value = "select u from AppUser u " + SEARCH_FILTER + " order by u.name asc",
           countQuery = "select count(u) from AppUser u " + SEARCH_FILTER)
    Page<AppUser> search(
            @Param("namePattern") String namePattern,
            @Param("emailPattern") String emailPattern,
            @Param("statusId") Integer statusId,
            Pageable pageable);
}
