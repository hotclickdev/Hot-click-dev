import unittest

from diccionario_datos import leer_bases, leer_entidad

FUENTE = '''
@Entity
@Table(name = "cosa_tb")
public class Cosa {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_cosa")
    private Long id;

    /** Nombre visible. */
    @Column(name = "nombre", nullable = false, length = 80)
    private String nombre = "x";

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "fk_id_empresa",
            nullable = false)
    private Empresa empresa;

    private Integer cantidad;

    @OneToMany(mappedBy = "cosa")
    private List<Otra> otras;

    @Transient
    private String calculado;

    private static final int TOPE = 3;

    public void hacer() {
        int local = 1;
    }
}
'''


class DiccionarioTest(unittest.TestCase):
    def test_columnas(self):
        tabla, clase, columnas = leer_entidad(FUENTE)
        self.assertEqual(("cosa_tb", "Cosa"), (tabla, clase))
        self.assertEqual(["id_cosa", "nombre", "fk_id_empresa", "cantidad"], [c[0] for c in columnas])
        self.assertEqual("clave primaria", columnas[0][2])
        self.assertEqual(("obligatorio, largo 80", "Nombre visible."), columnas[1][2:])
        self.assertEqual("obligatorio, apunta a Empresa", columnas[2][2])

    def test_hereda_las_columnas_de_la_superclase(self):
        base = """
@MappedSuperclass
public abstract class Base {
    @Column(name = "fk_id_estado", nullable = false)
    private Integer estado;
}
"""
        hija = """
@Entity
public class Hija extends Base {
    @Id private Long id;
}
"""
        _, _, columnas = leer_entidad(hija, leer_bases([base, hija]))
        self.assertEqual(["id", "fk_id_estado"], [c[0] for c in columnas])
        self.assertEqual("obligatorio", columnas[1][2])

    def test_ignora_lo_que_no_es_entidad(self):
        self.assertIsNone(leer_entidad("public class Dto { private String a; }"))


if __name__ == "__main__":
    unittest.main()
