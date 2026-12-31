// Casos de prueba de hotclick.yaml para `semgrep --test`. No se compila.
class CasosHotClick {

    Object sinRevisar(@PathVariable Long id) {
        // ruleid: hotclick-negocio-ajeno
        return pedidoRepository.findById(id);
    }

    Object revisado(@PathVariable Long id) {
        // ok: hotclick-negocio-ajeno
        var pedido = pedidoRepository.findById(id).orElseThrow();
        companyScope.assertCanAccess(pedido.getEmpresaId());
        return pedido;
    }

    // ruleid: hotclick-lector-escribe
    @PermiteLector
    @PostMapping("/cosas")
    Object escrituraPermitida() {
        return null;
    }

    // ok: hotclick-lector-escribe
    @PostMapping("/cosas")
    Object escrituraNormal() {
        return null;
    }

    // ruleid: hotclick-lector-escribe
    @PutMapping("/cosas")
    @PermiteLector
    Object escrituraReordenada() {
        return null;
    }

    @PermiteLector
    static class TodaDeLectura {
        // ruleid: hotclick-lector-escribe
        @DeleteMapping("/cosas")
        Object borrar() {
            return null;
        }
    }

    // ruleid: hotclick-lector-escribe
    @com.hotclick.security.PermiteLector
    @PostMapping("/cosas")
    Object escrituraConNombreCompleto() {
        return null;
    }

    @com.hotclick.security.PermiteLector
    static class TodaDeLecturaConNombreCompleto {
        // ruleid: hotclick-lector-escribe
        @PatchMapping("/cosas")
        Object cambiar() {
            return null;
        }
    }

    @GetMapping("/varios")
    Object getQueBorraTodo() {
        // ruleid: hotclick-get-que-escribe
        avisoRepository.deleteAll();
        return null;
    }

    // ruleid: hotclick-dinero-en-decimal
    private Double montoPendiente;

    // ruleid: hotclick-dinero-en-decimal
    void cobrar(double precioFinal) {
    }

    @GetMapping("/visto")
    Object getQueGuarda() {
        // ruleid: hotclick-get-que-escribe
        return avisoRepository.save(new Aviso());
    }

    @GetMapping("/lista")
    Object getQueLee() {
        // ok: hotclick-get-que-escribe
        return avisoRepository.findAll();
    }

    void dinero() {
        // ruleid: hotclick-dinero-en-decimal
        double montoTotal = 10.5;
        // ok: hotclick-dinero-en-decimal
        double costoUsd = 0.02;
        // ok: hotclick-dinero-en-decimal
        long precio = 1500;
    }
}
