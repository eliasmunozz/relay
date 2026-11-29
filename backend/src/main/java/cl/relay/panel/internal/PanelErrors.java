package cl.relay.panel.internal;

import cl.relay.members.AlreadyMemberException;
import cl.relay.members.InvalidTeamAccessException;
import cl.relay.members.InvitationCredentialsException;
import cl.relay.members.MemberActionForbiddenException;
import cl.relay.members.MemberNotFoundException;
import cl.relay.members.OtherOrganizationsException;
import cl.relay.structure.StructureConflictException;
import cl.relay.structure.StructureInvalidException;
import cl.relay.structure.StructureNotFoundException;
import cl.relay.users.InvalidFieldException;
import cl.relay.users.LinkExpiredException;
import cl.relay.web.Problems;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Problem responses of the panel API; titles and details are shown in the panel. */
@RestControllerAdvice(basePackages = "cl.relay.panel")
class PanelErrors {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ProblemDetail> invalid(MethodArgumentNotValidException e) {
        return Problems.invalid(e);
    }

    @ExceptionHandler(InvalidFieldException.class)
    ResponseEntity<ProblemDetail> invalidField(InvalidFieldException e) {
        return Problems.invalid(e.field(), e.getMessage());
    }

    @ExceptionHandler(LinkExpiredException.class)
    ResponseEntity<ProblemDetail> linkExpired() {
        return Problems.of(HttpStatus.GONE, "Enlace no válido", "El enlace venció o ya se usó.");
    }

    @ExceptionHandler(InvitationCredentialsException.class)
    ResponseEntity<ProblemDetail> wrongCredentials() {
        return Problems.of(HttpStatus.UNAUTHORIZED, "Contraseña incorrecta", "La contraseña no es correcta.");
    }

    @ExceptionHandler(MemberNotFoundException.class)
    ResponseEntity<ProblemDetail> memberNotFound() {
        return Problems.of(HttpStatus.NOT_FOUND, "No encontrado", "Esa persona o invitación no existe.");
    }

    @ExceptionHandler(MemberActionForbiddenException.class)
    ResponseEntity<ProblemDetail> forbidden() {
        return Problems.of(HttpStatus.FORBIDDEN, "Sin permiso", "No tienes permiso para hacer eso.");
    }

    @ExceptionHandler(AlreadyMemberException.class)
    ResponseEntity<ProblemDetail> alreadyMember() {
        return Problems.of(HttpStatus.CONFLICT, "Ya es miembro", "Esa persona ya es miembro de la organización.");
    }

    @ExceptionHandler(OtherOrganizationsException.class)
    ResponseEntity<ProblemDetail> otherOrganizations() {
        return Problems.of(
                HttpStatus.CONFLICT,
                "Pertenece a otras organizaciones",
                "Esta persona también pertenece a otras organizaciones; debe recuperar su contraseña con su correo.");
    }

    @ExceptionHandler(InvalidTeamAccessException.class)
    ResponseEntity<ProblemDetail> invalidTeamAccess() {
        return Problems.of(HttpStatus.BAD_REQUEST, "Áreas no válidas", "Revisa las áreas y sitios elegidos.");
    }

    @ExceptionHandler(StructureInvalidException.class)
    ResponseEntity<ProblemDetail> invalidStructure(StructureInvalidException e) {
        return Problems.invalid(e.errors());
    }

    @ExceptionHandler(StructureNotFoundException.class)
    ResponseEntity<ProblemDetail> structureNotFound() {
        return Problems.of(HttpStatus.NOT_FOUND, "No encontrado", "No existe.");
    }

    @ExceptionHandler(StructureConflictException.class)
    ResponseEntity<ProblemDetail> structureConflict(StructureConflictException e) {
        return Problems.of(HttpStatus.CONFLICT, e.title(), e.getMessage());
    }
}
