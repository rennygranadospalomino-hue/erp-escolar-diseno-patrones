package com.premium.erp.matricula;

import com.premium.erp.dominio.Matricula;
import com.premium.erp.dominio.Seccion;
import com.premium.erp.core.auditoria.AuditService;
import com.premium.erp.core.security.Tenant;
import com.premium.erp.finanzas.FinanzasService;
import com.premium.erp.shared.ApiException;
import java.math.BigDecimal;
import com.premium.erp.matricula.repository.MatriculaRepository;
import com.premium.erp.matricula.repository.MatriculaRepository.VacanteDto;
import com.premium.erp.matricula.repository.MatriculaRepository.SeccionLock;
import com.premium.erp.matricula.repository.MatriculaRepository.MatriculaLock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MatriculaService {
    private static final Set<String> ESTADOS = Set.of("MATRICULADO", "RETIRADO", "TRASLADADO");

    private final MatriculaRepository repositorio;
    private final AuditService audit;
    private final FinanzasService finanzas;

    public MatriculaService(MatriculaRepository repositorio, AuditService audit, FinanzasService finanzas) {
        this.repositorio = repositorio;
        this.audit = audit;
        this.finanzas = finanzas;
    }

    public List<Matricula> listar(long e, Long anioId, Long seccionId, Long alumnoId, String estado) {
        if (estado != null && !estado.isBlank() && !ESTADOS.contains(estado)) throw ApiException.badRequest("Estado invalido");
        return repositorio.listar(e, anioId, seccionId, alumnoId, estado);
    }

    public Matricula obtener(long e, long id) {
        return repositorio.obtener(e, id);
    }

    public List<VacanteDto> vacantes(long e, long anioId) {
        return repositorio.vacantes(e, anioId);
    }

    /** Matricula validando año abierto, alumno activo, seccion del mismo año con vacante y sin matricula previa en el año. */
    @Transactional
    public long matricular(long e, long anioId, long alumnoId, long seccionId, String observaciones, boolean ignorarDeuda) {
        SeccionLock s = bloquearSeccion(e, seccionId);
        if (s.anioEscolarId() != anioId) throw ApiException.badRequest("La seccion no pertenece al año escolar indicado");
        if (!s.activo()) throw ApiException.badRequest("La seccion esta inactiva");
        String estadoAnio = repositorio.estadoAnio(e, anioId);
        if ("CERRADO".equals(estadoAnio)) throw ApiException.badRequest("El año escolar esta cerrado");
        String estadoAlumno = repositorio.estadoAlumno(e, alumnoId);
        if (!"ACTIVO".equals(estadoAlumno)) throw ApiException.badRequest("El alumno no esta activo (" + estadoAlumno + ")");
        String previa = repositorio.matriculaPrevia(anioId, alumnoId);
        if (previa != null) {
            throw ApiException.conflict("El alumno ya tiene matricula en ese año (estado " + previa + ")");
        }
        verificarVacante(seccionId, s.capacidad());
        BigDecimal deuda = finanzas.deudaVencida(e, alumnoId);
        boolean conDeuda = deuda.signum() > 0;
        if (conDeuda) {
            if (!ignorarDeuda) {
                throw ApiException.conflict("El alumno tiene deuda vencida de S/ " + deuda
                        + ". Regularice el pago o, con permiso de finanzas, matricule con ignorarDeuda=true");
            }
            if (!Tenant.tienePermiso("finanzas.manage")) {
                throw ApiException.forbidden("Solo un usuario con permiso de finanzas puede matricular con deuda");
            }
        }
        long id = repositorio.insertar(e, anioId, alumnoId, seccionId, observaciones);
        Map<String, Object> det = new LinkedHashMap<>();
        det.put("alumnoId", alumnoId);
        det.put("seccionId", seccionId);
        if (conDeuda) det.put("matriculadoConDeuda", deuda);
        audit.registrar(e, "CREAR", "matricula", id, det);
        return id;
    }

    @Transactional
    public void cambiarEstado(long e, long id, String estado) {
        if (!ESTADOS.contains(estado)) throw ApiException.badRequest("Estado invalido: " + ESTADOS);
        MatriculaLock m = bloquearMatricula(e, id);
        if ("MATRICULADO".equals(estado) && !"MATRICULADO".equals(m.estado())) {
            SeccionLock s = bloquearSeccion(e, m.seccionId());
            verificarVacante(m.seccionId(), s.capacidad());
        }
        repositorio.actualizarEstado(id, estado);
        Map<String, Object> det = new LinkedHashMap<>();
        det.put("de", m.estado());
        det.put("a", estado);
        audit.registrar(e, "ESTADO", "matricula", id, det);
    }

    /** Cambia de seccion dentro del mismo año escolar (la matricula debe estar vigente). */
    @Transactional
    public void trasladar(long e, long id, long nuevaSeccionId) {
        MatriculaLock m = bloquearMatricula(e, id);
        if (!"MATRICULADO".equals(m.estado())) throw ApiException.badRequest("Solo se traslada una matricula vigente");
        if (m.seccionId() == nuevaSeccionId) throw ApiException.badRequest("El alumno ya esta en esa seccion");
        SeccionLock s = bloquearSeccion(e, nuevaSeccionId);
        if (s.anioEscolarId().longValue() != m.anioEscolarId().longValue()) {
            throw ApiException.badRequest("La nueva seccion debe ser del mismo año escolar");
        }
        if (!s.activo()) throw ApiException.badRequest("La seccion esta inactiva");
        verificarVacante(nuevaSeccionId, s.capacidad());
        repositorio.actualizarSeccion(id, nuevaSeccionId);
        Map<String, Object> det = new LinkedHashMap<>();
        det.put("seccionAnterior", m.seccionId());
        det.put("seccionNueva", nuevaSeccionId);
        audit.registrar(e, "TRASLADO", "matricula", id, det);
    }

    // ---- internos ----

    private SeccionLock bloquearSeccion(long e, long seccionId) {
        return repositorio.bloquearSeccion(e, seccionId);
    }

    private MatriculaLock bloquearMatricula(long e, long id) {
        return repositorio.bloquearMatricula(e, id);
    }

    /** La fila de la seccion ya esta bloqueada (FOR UPDATE), por lo que el conteo es seguro ante matriculas simultaneas. */
    private void verificarVacante(long seccionId, int capacidad) {
        Integer ocupadas = repositorio.ocupadas(seccionId);
        if (ocupadas != null && !Seccion.tieneVacante(capacidad, ocupadas)) {
            throw ApiException.conflict("La seccion no tiene vacantes (" + ocupadas + "/" + capacidad + ")");
        }
    }
}
