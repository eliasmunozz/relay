package cl.relay.platform.internal;

import cl.relay.ai.AiUnavailableException;
import cl.relay.members.AlreadyMemberException;
import cl.relay.members.InvalidTeamAccessException;
import cl.relay.members.MemberActionForbiddenException;
import cl.relay.members.MemberNotFoundException;
import cl.relay.members.OtherOrganizationsException;
import cl.relay.organizations.OrganizationNotFoundException;
import cl.relay.organizations.SlugAlreadyTakenException;
import cl.relay.users.InvalidFieldException;
import cl.relay.web.Problems;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Problem responses of the platform organizations and members API (same texts as the panel's). */
@RestControllerAdvice(
        assignableTypes = {
            PlatformOrganizationsController.class,
            PlatformOrganizationMembersController.class,
            PlatformOrganizationAiController.class
        })
class PlatformOrganizationsErrors {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ProblemDetail> invalid(MethodArgumentNotValidException e) {
        return Problems.invalid(e);
    }

    @ExceptionHandler(InvalidFieldException.class)
    ResponseEntity<ProblemDetail> invalidField(InvalidFieldException e) {
        return Problems.invalid(e.field(), e.getMessage());
    }

    @ExceptionHandler(SlugAlreadyTakenException.class)
    ResponseEntity<ProblemDetail> slugTaken(SlugAlreadyTakenException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.CONFLICT, "Ya existe una organización con ese identificador.");
        problem.setTitle("Identificador ocupado");
        return ResponseEntity.status(HttpStatus.CONFLICT).body(problem);
    }

    @ExceptionHandler(OrganizationNotFoundException.class)
    ResponseEntity<ProblemDetail> notFound(OrganizationNotFoundException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "La organización no existe.");
        problem.setTitle("No encontrada");
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(problem);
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

    @ExceptionHandler(AiUnavailableException.class)
    ResponseEntity<ProblemDetail> aiUnavailable(AiUnavailableException e) {
        return switch (e.reason()) {
            case NOT_CONFIGURED ->
                Problems.of(
                        HttpStatus.CONFLICT, "IA sin configurar", "El servidor no tiene la clave de la API de Claude.");
            case DISABLED ->
                Problems.of(HttpStatus.CONFLICT, "IA apagada", "La IA está apagada para esta organización.");
            case LIMIT_REACHED ->
                Problems.of(
                        HttpStatus.CONFLICT, "Tope alcanzado", "La organización llegó a su tope mensual de tokens.");
            case API_ERROR ->
                Problems.of(
                        HttpStatus.BAD_GATEWAY,
                        "La IA no respondió",
                        "La API de Claude no respondió. Intenta de nuevo en un rato.");
        };
    }
}
