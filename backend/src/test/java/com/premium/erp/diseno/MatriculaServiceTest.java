package com.premium.erp.diseno;

import com.premium.erp.core.auditoria.AuditService;
import com.premium.erp.finanzas.FinanzasService;
import com.premium.erp.matricula.MatriculaService;
import com.premium.erp.matricula.repository.MatriculaRepository;
import com.premium.erp.shared.ApiException;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MatriculaServiceTest {
    private final MatriculaRepository repo = mock(MatriculaRepository.class);
    private final FinanzasService finanzas = mock(FinanzasService.class);
    private final AuditService audit = mock(AuditService.class);
    private final MatriculaService servicio = new MatriculaService(repo, audit, finanzas);

    private void preparar(int ocupadas) {
        when(repo.bloquearSeccion(1, 4)).thenReturn(new MatriculaRepository.SeccionLock(4L, 2L, 10, true));
        when(repo.estadoAnio(1, 2)).thenReturn("ABIERTO");
        when(repo.estadoAlumno(1, 3)).thenReturn("ACTIVO");
        when(repo.ocupadas(4)).thenReturn(ocupadas);
    }

    @Test void seccionLlenaImpideInscripcion() {
        preparar(10);
        assertThrows(ApiException.class, () -> servicio.matricular(1, 2, 3, 4, null, false));
        verify(repo, never()).insertar(anyLong(), anyLong(), anyLong(), anyLong(), any());
    }

    @Test void ultimaVacantePermiteInscripcion() {
        preparar(9);
        when(finanzas.deudaVencida(1, 3)).thenReturn(BigDecimal.ZERO);
        when(repo.insertar(1, 2, 3, 4, null)).thenReturn(42L);
        assertEquals(42L, servicio.matricular(1, 2, 3, 4, null, false));
    }
}
