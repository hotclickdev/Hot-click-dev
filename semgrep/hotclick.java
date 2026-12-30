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
