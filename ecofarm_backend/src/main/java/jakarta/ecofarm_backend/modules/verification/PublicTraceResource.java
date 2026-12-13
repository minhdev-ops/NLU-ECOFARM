package jakarta.ecofarm_backend.modules.verification;

import jakarta.ecofarm_backend.modules.verification.dto.PublicTrace;
import jakarta.ecofarm_backend.modules.verification.dto.TraceLedgerResponse;
import jakarta.ecofarm_backend.modules.verification.dto.VerifyResult;
import jakarta.ecofarm_backend.modules.verification.facade.TraceFacade;
import jakarta.inject.Inject;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;

@Path("/trace")
@Produces(MediaType.APPLICATION_JSON)
public class PublicTraceResource {

    @Inject
    private TraceFacade traceFacade;

    @Context
    private HttpServletRequest servletRequest;

    @GET
    @Path("/{code}")
    public PublicTrace getTrace(@PathParam("code") String code) {
        return traceFacade.getTrace(code, resolveClientIp(), resolveUserAgent());
    }

    @POST
    @Path("/{code}/verify")
    public VerifyResult verifyTrace(@PathParam("code") String code) {
        return traceFacade.verifyTrace(code);
    }

    @GET
    @Path("/{code}/ledger")
    public TraceLedgerResponse getLedger(@PathParam("code") String code) {
        return traceFacade.getLedger(code);
    }

    private String resolveClientIp() {
        if (servletRequest == null) return null;
        String forwarded = servletRequest.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return servletRequest.getRemoteAddr();
    }

    private String resolveUserAgent() {
        return servletRequest != null ? servletRequest.getHeader("User-Agent") : null;
    }
}
