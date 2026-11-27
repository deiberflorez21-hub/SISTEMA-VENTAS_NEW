import javax.swing.*;
import javax.swing.border.*;
import javax.swing.table.*;
import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.text.*;
import java.time.*;
import java.time.format.*;
import java.util.*;
import java.util.List;
import java.util.function.*;

/**
 * CastilloVentas - Sistema de Ventas e Inventario
 * ─────────────────────────────────────────────────
 * Versión 2.2 — Proveedores, precio mayorista automático,
 * gestión completa de tipos, ganancia por producto/cliente y CSV de balance.
 *
 * Compilar : javac -encoding UTF-8 CastilloVentas.java
 * Ejecutar : java CastilloVentas
 *
 * Credenciales por defecto:
 *   admin    / admin123  (Administrador)
 *   vendedor / 1234      (Vendedor)
 */
public class CastilloVentas {

    // ══════════════════════════════════════════════════════════════════
    //  CONSTANTES DE DISEÑO  — Paleta de colores y fuentes
    // ══════════════════════════════════════════════════════════════════
    static final Color
        C_SIDEBAR    = new Color(0x1A237E),
        C_SIDEBAR_H  = new Color(0x283593),
        C_ACCENT     = new Color(0x3F51B5),
        C_ACCENT2    = new Color(0x5C6BC0),
        C_SUCCESS    = new Color(0x2E7D32),
        C_DANGER     = new Color(0xC62828),
        C_WARNING    = new Color(0xE65100),
        C_FONDO      = new Color(0xF0F2F5),
        C_CARD       = new Color(0xFFFFFF),
        C_TEXT       = new Color(0x212121),
        C_TEXT_LIGHT = new Color(0x757575),
        C_BORDER     = new Color(0xE0E0E0);

    static final Font
        F_TITLE  = new Font("Segoe UI", Font.BOLD, 26),
        F_HEADER = new Font("Segoe UI", Font.BOLD, 15),
        F_BODY   = new Font("Segoe UI", Font.PLAIN, 14),
        F_SMALL  = new Font("Segoe UI", Font.PLAIN, 12),
        F_BOLD   = new Font("Segoe UI", Font.BOLD, 14),
        F_MONO   = new Font("Consolas", Font.PLAIN, 13);

    static final DecimalFormat COP;
    static {
        DecimalFormatSymbols s = new DecimalFormatSymbols();
        s.setGroupingSeparator('.');
        s.setDecimalSeparator(',');
        COP = new DecimalFormat("$ #,##0", s);
    }

    static final File ARCH = new File("castilloventas.dat");

    // ══════════════════════════════════════════════════════════════════
    //  ESTADO GLOBAL
    // ══════════════════════════════════════════════════════════════════
    static HashMap<String, ArrayList<Object[]>> db = new HashMap<>();
    static JFrame ventana;
    static JPanel centro;
    static JPanel sidebarPanel;
    static String usuario, rol;
    static JButton btnActivo = null;

    // ══════════════════════════════════════════════════════════════════
    //  UTILITARIOS
    // ══════════════════════════════════════════════════════════════════
    static String cop(long v) { return COP.format(v) + " COP"; }

    static String sha256(String txt) {
        try {
            MessageDigest d = MessageDigest.getInstance("SHA-256");
            byte[] h = d.digest(txt.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : h) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) { return txt; }
    }

    static String escaparCsv(Object val) {
        String s = val == null ? "" : String.valueOf(val);
        s = s.replace("\r", " ").replace("\n", " ");
        if (s.contains(";") || s.contains("\"")) {
            s = "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    // ══════════════════════════════════════════════════════════════════
    //  PERSISTENCIA Y MIGRACIÓN
    // ══════════════════════════════════════════════════════════════════
    @SuppressWarnings("unchecked")
    static void cargar() {
        File resp = new File("castilloventas_respaldo_antes_v2.2.dat");
        if (ARCH.exists() && !resp.exists()) {
            try { Files.copy(ARCH.toPath(), resp.toPath()); } catch (IOException ignored) {}
        }
        try (ObjectInputStream in = new ObjectInputStream(new FileInputStream(ARCH))) {
            db = (HashMap<String, ArrayList<Object[]>>) in.readObject();
            migrarContrasenas();
            migrarEstructura();
        } catch (Exception e) {
            semilla();
            migrarEstructura();
            guardar();
        }
    }

    /**
     * Producto: [0]=id, [1]=nombre, [2]=tipo, [3]=precioVenta(minorista), [4]=stock, [5]=precioCompra, [6]=precioMayorista
     * Cliente : [0]=id, [1]=nombre, [2]=doc, [3]=tel, [4]=email, [5]=descr, [6]=tipo("Minorista"/"Mayorista")
     * Proveedor:[0]=id, [1]=nombre, [2]=tipoProducto, [3]=cantidad, [4]=docNit, [5]=telefono, [6]=correo, [7]=descripcion
     * Venta   : [0]=id, [1]=fecha, [2]=cliente, [3]=total, [4]=detalle, [5]=descGlobal, [6]=bruta, [7]=desc, [8]=iva, [9]=costo, [10]=List<Object[]> items
     */
    static void migrarEstructura() {
        for (String k : new String[]{"productos", "clientes", "ventas", "usuarios", "categorias", "proveedores"})
            db.computeIfAbsent(k, x -> new ArrayList<>());

        ArrayList<Object[]> prods = db.get("productos");
        for (int i = 0; i < prods.size(); i++) {
            Object[] r = prods.get(i);
            if (r.length < 6) {
                Object[] n = Arrays.copyOf(r, 7);
                n[5] = 0L;
                n[6] = 0L;
                prods.set(i, n);
            } else if (r.length < 7) {
                Object[] n = Arrays.copyOf(r, 7);
                n[6] = 0L;
                prods.set(i, n);
            }
        }

        ArrayList<Object[]> clis = db.get("clientes");
        for (int i = 0; i < clis.size(); i++) {
            Object[] r = clis.get(i);
            if (r.length < 7) {
                Object[] n = Arrays.copyOf(r, 7);
                if (n[4] == null) n[4] = "";
                if (n[5] == null) n[5] = "";
                if (n[6] == null) n[6] = "Minorista";
                clis.set(i, n);
            }
        }

        ArrayList<Object[]> provs = db.get("proveedores");
        for (int i = 0; i < provs.size(); i++) {
            Object[] r = provs.get(i);
            if (r.length < 8) {
                Object[] n = Arrays.copyOf(r, 8);
                for (int k = 4; k < 8; k++) if (n[k] == null) n[k] = "";
                if (!(n[3] instanceof Integer)) n[3] = 0;
                provs.set(i, n);
            }
        }

        ArrayList<Object[]> cats = db.get("categorias");
        Set<String> existentes = new HashSet<>();
        for (Object[] c : cats) existentes.add(((String) c[0]).toLowerCase());
        for (Object[] r : prods) {
            String c = String.valueOf(r[2]);
            if (!c.isBlank() && existentes.add(c.toLowerCase())) cats.add(new Object[]{c});
        }
        for (Object[] pv : provs) {
            String c = String.valueOf(pv[2]);
            if (!c.isBlank() && existentes.add(c.toLowerCase())) cats.add(new Object[]{c});
        }
        guardar();
    }

    static void guardar() {
        try (ObjectOutputStream o = new ObjectOutputStream(new FileOutputStream(ARCH))) {
            o.writeObject(db);
        } catch (IOException e) { e.printStackTrace(); }
    }

    static void migrarContrasenas() {
        if (!db.containsKey("usuarios")) return;
        for (Object[] u : db.get("usuarios")) {
            String pass = (String) u[1];
            if (pass.length() != 64 || !pass.matches("[0-9a-f]+")) {
                u[1] = sha256(pass);
            }
        }
        guardar();
    }

    static void semilla() {
        db.put("productos", new ArrayList<>(List.of(
            new Object[]{1, "Camiseta Básica",   "Ropa",       35000L,  40,  20000L, 28000L},
            new Object[]{2, "Jean Clásico",      "Ropa",      120000L,  25,  70000L, 95000L},
            new Object[]{3, "Gorra Deportiva",   "Accesorios", 28000L,   3,  15000L, 22000L},
            new Object[]{4, "Tenis Urbanos",     "Calzado",   210000L,  15, 130000L, 175000L},
            new Object[]{5, "Morral Escolar",    "Accesorios", 85000L,  10,  50000L, 68000L},
            new Object[]{6, "Chaqueta de Cuero", "Ropa",      350000L,   8, 220000L, 290000L},
            new Object[]{7, "Cinturón de Cuero", "Accesorios", 45000L,  20,  25000L, 35000L},
            new Object[]{8, "Botas de Montaña",  "Calzado",   280000L,  12, 175000L, 230000L})));

        db.put("clientes", new ArrayList<>(List.of(
            new Object[]{1, "Juan Pérez",    "1098765432", "3101234567", "juan@email.com",   "Compra para uso personal",            "Minorista"},
            new Object[]{2, "María Gómez",   "52123456",   "3209876543", "maria@email.com",  "Dueña de tienda, compra por docenas", "Mayorista"},
            new Object[]{3, "Carlos Rivera", "80456789",   "3151122334", "carlos@email.com", "",                                    "Minorista"},
            new Object[]{4, "Ana Martínez",  "1095123456", "3002233445", "ana@email.com",    "Revende ropa en ferias",              "Mayorista"})));

        db.put("proveedores", new ArrayList<>(List.of(
            new Object[]{1, "Textiles del Norte S.A.S.", "Ropa",       150, "900123456-1", "3114567890", "ventas@textilesnorte.co", "Proveedor principal de camisetas y jeans"},
            new Object[]{2, "Calzado Andino Ltda.",      "Calzado",     60, "890987654-3", "3167891234", "pedidos@calzadoandino.co", "Despachos semanales desde fábrica"},
            new Object[]{3, "Marroquinería Oriente",     "Accesorios",  90, "1090456123-0", "3183344556", "contacto@marroquineria.co", "Cinturones, morrales y gorras"})));

        db.put("usuarios", new ArrayList<>(List.of(
            new Object[]{"admin",    sha256("admin123"), "Administrador", "Activo"},
            new Object[]{"vendedor", sha256("1234"),     "Vendedor",      "Activo"})));

        db.put("categorias", new ArrayList<>(List.of(
            new Object[]{"Ropa"}, new Object[]{"Calzado"}, new Object[]{"Accesorios"})));

        ArrayList<Object[]> v = new ArrayList<>();
        Random r = new Random(7);
        for (int i = 0; i < 14; i++) {
            long t = (r.nextInt(30) + 5) * 10000L;
            int desc = r.nextInt(4) * 5;
            v.add(new Object[]{
                i + 1,
                LocalDateTime.now().minusDays(i * 12L)
                    .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")),
                "Cliente general",
                t,
                "Venta de ejemplo " + (i + 1),
                desc
            });
        }
        db.put("ventas", v);
    }

    static int sigId(List<Object[]> d) {
        int m = 0;
        for (Object[] r : d) if (r[0] instanceof Integer) m = Math.max(m, (Integer) r[0]);
        return m + 1;
    }

    static long precioParaCliente(Object[] prod, String tipoCliente) {
        long minorista = prod[3] instanceof Long ? (Long) prod[3] : 0L;
        long mayorista = prod.length > 6 && prod[6] instanceof Long ? (Long) prod[6] : 0L;
        if ("Mayorista".equalsIgnoreCase(tipoCliente) && mayorista > 0) {
            return mayorista;
        }
        return minorista;
    }

    static long[] desglose(Object[] v) {
        if (v.length >= 10)
            return new long[]{(Long) v[6], (Long) v[7], (Long) v[8], (Long) v[9], 1};
        long total = (Long) v[3];
        int d = v.length > 5 && v[5] instanceof Integer ? (Integer) v[5] : 0;
        long base = Math.round(total / 1.19);
        long iva = total - base;
        long bruta = d >= 100 ? base : Math.round(base * 100.0 / (100 - d));
        return new long[]{bruta, bruta - base, iva, 0, 0};
    }

    static String pedirNuevoTipo(Component padre) {
        String nom = JOptionPane.showInputDialog(padre, "Nombre del nuevo tipo de producto:",
            "Nuevo tipo de producto", JOptionPane.PLAIN_MESSAGE);
        if (nom == null) return null;
        nom = nom.trim();
        if (nom.isEmpty()) {
            JOptionPane.showMessageDialog(padre, "El nombre no puede estar vacío.", "Error", JOptionPane.ERROR_MESSAGE);
            return null;
        }
        for (Object[] c : db.get("categorias")) {
            if (((String) c[0]).equalsIgnoreCase(nom)) {
                JOptionPane.showMessageDialog(padre, "Ese tipo ya existe: \"" + c[0] + "\".", "Aviso", JOptionPane.INFORMATION_MESSAGE);
                return (String) c[0];
            }
        }
        db.get("categorias").add(new Object[]{nom});
        guardar();
        return nom;
    }

    static void abrirDialogoGestionarTipos(Component padre, Runnable onCambio) {
        JDialog dlg = new JDialog(ventana, "Gestionar Tipos de Producto", true);
        dlg.setLayout(new BorderLayout(10, 10));
        dlg.setSize(460, 380);
        dlg.setLocationRelativeTo(padre);

        DefaultListModel<String> listModel = new DefaultListModel<>();
        JList<String> lista = new JList<>(listModel);
        lista.setFont(F_BODY);
        lista.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);

        Runnable cargarLista = () -> {
            listModel.clear();
            for (Object[] c : db.get("categorias")) listModel.addElement((String) c[0]);
        };
        cargarLista.run();

        JButton btnCrear = btn("+ Crear", new Color(0x2E7D32));
        JButton btnRenombrar = btn("✏ Renombrar", C_ACCENT);
        JButton btnEliminar = btn("🗑 Eliminar", C_DANGER);
        JButton btnCerrar = btn("Cerrar", C_TEXT_LIGHT);

        btnCrear.addActionListener(e -> {
            if (pedirNuevoTipo(dlg) != null) {
                cargarLista.run();
                if (onCambio != null) onCambio.run();
            }
        });

        btnRenombrar.addActionListener(e -> {
            String sel = lista.getSelectedValue();
            if (sel == null) {
                JOptionPane.showMessageDialog(dlg, "Selecciona un tipo para renombrar.", "Aviso", JOptionPane.INFORMATION_MESSAGE);
                return;
            }
            String nuevo = JOptionPane.showInputDialog(dlg, "Nuevo nombre para \"" + sel + "\":", sel);
            if (nuevo == null) return;
            nuevo = nuevo.trim();
            if (nuevo.isEmpty()) {
                JOptionPane.showMessageDialog(dlg, "El nombre no puede estar vacío.", "Error", JOptionPane.ERROR_MESSAGE);
                return;
            }
            for (Object[] c : db.get("categorias")) {
                if (!c[0].equals(sel) && ((String) c[0]).equalsIgnoreCase(nuevo)) {
                    JOptionPane.showMessageDialog(dlg, "Ya existe un tipo llamado \"" + c[0] + "\".", "Error", JOptionPane.ERROR_MESSAGE);
                    return;
                }
            }
            for (Object[] c : db.get("categorias")) {
                if (c[0].equals(sel)) c[0] = nuevo;
            }
            for (Object[] pr : db.get("productos")) {
                if (sel.equals(pr[2])) pr[2] = nuevo;
            }
            for (Object[] pv : db.get("proveedores")) {
                if (sel.equals(pv[2])) pv[2] = nuevo;
            }
            guardar();
            cargarLista.run();
            if (onCambio != null) onCambio.run();
            JOptionPane.showMessageDialog(dlg, "✅ Tipo renombrado a \"" + nuevo + "\".", "Listo", JOptionPane.INFORMATION_MESSAGE);
        });

        btnEliminar.addActionListener(e -> {
            String sel = lista.getSelectedValue();
            if (sel == null) {
                JOptionPane.showMessageDialog(dlg, "Selecciona un tipo para eliminar.", "Aviso", JOptionPane.INFORMATION_MESSAGE);
                return;
            }
            long enProds = db.get("productos").stream().filter(pr -> sel.equals(pr[2])).count();
            long enProvs = db.get("proveedores").stream().filter(pv -> sel.equals(pv[2])).count();
            if (enProds > 0 || enProvs > 0) {
                int opt = JOptionPane.showConfirmDialog(dlg,
                    "El tipo \"" + sel + "\" está en uso por " + enProds + " producto(s) y " + enProvs + " proveedor(es).\n"
                    + "¿Deseas moverlos a \"Sin tipo\" y eliminar este tipo?",
                    "Tipo en uso", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
                if (opt != JOptionPane.YES_OPTION) return;
                boolean existeSinTipo = db.get("categorias").stream().anyMatch(c -> "Sin tipo".equalsIgnoreCase((String) c[0]));
                if (!existeSinTipo) db.get("categorias").add(new Object[]{"Sin tipo"});
                for (Object[] pr : db.get("productos")) if (sel.equals(pr[2])) pr[2] = "Sin tipo";
                for (Object[] pv : db.get("proveedores")) if (sel.equals(pv[2])) pv[2] = "Sin tipo";
            } else {
                int opt = JOptionPane.showConfirmDialog(dlg, "¿Eliminar el tipo \"" + sel + "\"?", "Confirmar", JOptionPane.YES_NO_OPTION);
                if (opt != JOptionPane.YES_OPTION) return;
            }
            db.get("categorias").removeIf(c -> sel.equals(c[0]));
            guardar();
            cargarLista.run();
            if (onCambio != null) onCambio.run();
        });

        btnCerrar.addActionListener(e -> dlg.dispose());

        JPanel acciones = new JPanel(new GridLayout(0, 1, 0, 8));
        acciones.add(btnCrear);
        acciones.add(btnRenombrar);
        acciones.add(btnEliminar);
        acciones.add(Box.createVerticalGlue());
        acciones.add(btnCerrar);

        JPanel body = new JPanel(new BorderLayout(12, 0));
        body.setBorder(new EmptyBorder(16, 16, 16, 16));
        body.setBackground(Color.WHITE);
        body.add(new JScrollPane(lista), BorderLayout.CENTER);
        body.add(acciones, BorderLayout.EAST);

        dlg.add(body, BorderLayout.CENTER);
        dlg.setVisible(true);
    }

    // ══════════════════════════════════════════════════════════════════
    //  COMPONENTES DE ESTILO
    // ══════════════════════════════════════════════════════════════════
    static JButton btn(String txt, Color bg) {
        JButton b = new JButton(txt) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Color base = getModel().isPressed() ? bg.darker() :
                             getModel().isRollover() ? bg.brighter() : bg;
                g2.setColor(base);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 10, 10);
                g2.setColor(Color.WHITE);
                g2.setFont(getFont());
                FontMetrics fm = g2.getFontMetrics();
                int x = (getWidth() - fm.stringWidth(getText())) / 2;
                int y = (getHeight() + fm.getAscent() - fm.getDescent()) / 2;
                g2.drawString(getText(), x, y);
                g2.dispose();
            }
            @Override protected void paintBorder(Graphics g) {}
        };
        b.setFont(F_BOLD);
        b.setForeground(Color.WHITE);
        b.setContentAreaFilled(false);
        b.setFocusPainted(false);
        b.setBorder(new EmptyBorder(10, 18, 10, 18));
        b.setCursor(new Cursor(Cursor.HAND_CURSOR));
        b.setPreferredSize(new Dimension(Math.max(95, b.getPreferredSize().width), 38));
        return b;
    }

    static JTable tabla(DefaultTableModel m) {
        JTable t = new JTable(m) {
            @Override public Component prepareRenderer(TableCellRenderer r, int row, int col) {
                Component c = super.prepareRenderer(r, row, col);
                if (!isRowSelected(row)) c.setBackground(row % 2 == 0 ? Color.WHITE : new Color(0xF8F9FA));
                else c.setBackground(new Color(0xC5CAE9));
                return c;
            }
        };
        t.setRowHeight(34);
        t.setFont(F_BODY);
        t.setSelectionBackground(new Color(0xC5CAE9));
        t.setSelectionForeground(C_TEXT);
        t.setGridColor(new Color(0xEEEEEE));
        t.setIntercellSpacing(new Dimension(0, 1));
        t.setShowVerticalLines(false);

        JTableHeader h = t.getTableHeader();
        h.setBackground(C_ACCENT);
        h.setForeground(Color.WHITE);
        h.setFont(F_BOLD);
        h.setPreferredSize(new Dimension(0, 40));
        h.setReorderingAllowed(false);
        return t;
    }

    static JPanel base(String titulo, String subtitulo) {
        JPanel p = new JPanel(new BorderLayout(10, 10));
        p.setBackground(C_FONDO);
        p.setBorder(new EmptyBorder(25, 25, 20, 25));

        JPanel headerPanel = new JPanel(new BorderLayout());
        headerPanel.setOpaque(false);

        JLabel l = new JLabel(titulo);
        l.setFont(F_TITLE);
        l.setForeground(C_TEXT);
        headerPanel.add(l, BorderLayout.NORTH);

        if (subtitulo != null) {
            JLabel sub = new JLabel(subtitulo);
            sub.setFont(F_SMALL);
            sub.setForeground(C_TEXT_LIGHT);
            sub.setBorder(new EmptyBorder(2, 0, 0, 0));
            headerPanel.add(sub, BorderLayout.CENTER);
        }

        JSeparator sep = new JSeparator();
        sep.setForeground(C_BORDER);
        sep.setBorder(new EmptyBorder(8, 0, 0, 0));
        headerPanel.add(sep, BorderLayout.SOUTH);

        p.add(headerPanel, BorderLayout.NORTH);
        return p;
    }

    static JPanel tarjeta(String titulo, String valor, Color bg, String icono) {
        JPanel p = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(bg);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
                g2.setColor(new Color(255, 255, 255, 30));
                g2.fillOval(getWidth() - 60, -20, 100, 100);
                g2.dispose();
            }
        };
        p.setOpaque(false);
        p.setBorder(new EmptyBorder(18, 20, 18, 20));

        JLabel iconLabel = new JLabel(icono);
        iconLabel.setFont(new Font("Segoe UI Emoji", Font.PLAIN, 28));
        iconLabel.setForeground(new Color(255, 255, 255, 180));

        JPanel txtPanel = new JPanel(new GridLayout(2, 1, 0, 4));
        txtPanel.setOpaque(false);

        JLabel valLabel = new JLabel(valor);
        valLabel.setFont(new Font("Segoe UI", Font.BOLD, 19));
        valLabel.setForeground(Color.WHITE);

        JLabel titLabel = new JLabel(titulo.toUpperCase());
        titLabel.setFont(new Font("Segoe UI", Font.BOLD, 11));
        titLabel.setForeground(new Color(255, 255, 255, 200));

        txtPanel.add(valLabel);
        txtPanel.add(titLabel);

        p.add(iconLabel, BorderLayout.WEST);
        p.add(txtPanel, BorderLayout.CENTER);
        return p;
    }

    static JTextField campo(String placeholder) {
        JTextField tf = new JTextField();
        tf.setFont(F_BODY);
        tf.setBorder(BorderFactory.createCompoundBorder(
            new LineBorder(C_BORDER, 1, true),
            new EmptyBorder(8, 12, 8, 12)));
        tf.setBackground(Color.WHITE);
        tf.setForeground(C_TEXT);
        return tf;
    }

    static JPanel campoConLabel(String label, JComponent comp) {
        JPanel p = new JPanel(new BorderLayout(5, 5));
        p.setOpaque(false);
        JLabel l = new JLabel(label);
        l.setFont(F_BOLD);
        l.setForeground(C_TEXT);
        p.add(l, BorderLayout.NORTH);
        p.add(comp, BorderLayout.CENTER);
        return p;
    }

    // ══════════════════════════════════════════════════════════════════
    //  LOGIN
    // ══════════════════════════════════════════════════════════════════
    static void login() {
        JFrame f = new JFrame("CastilloVentas v2.2 — Acceso al Sistema");
        f.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        f.setResizable(false);

        JPanel izq = new JPanel(new GridBagLayout()) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                GradientPaint gp = new GradientPaint(0, 0, C_SIDEBAR, 0, getHeight(), new Color(0x311B92));
                g2.setPaint(gp);
                g2.fillRect(0, 0, getWidth(), getHeight());
                g2.setColor(new Color(255, 255, 255, 15));
                g2.fillOval(-40, -40, 200, 200);
                g2.fillOval(getWidth() - 100, getHeight() - 100, 200, 200);
                g2.dispose();
            }
        };

        JPanel logoBox = new JPanel();
        logoBox.setOpaque(false);
        logoBox.setLayout(new BoxLayout(logoBox, BoxLayout.Y_AXIS));

        JLabel iconLabel = new JLabel("🏪");
        iconLabel.setFont(new Font("Segoe UI Emoji", Font.PLAIN, 56));
        iconLabel.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel titulo = new JLabel("<html><center><b style='font-size:28px'>Castillo<br>Ventas</b></center></html>");
        titulo.setForeground(Color.WHITE);
        titulo.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel sub = new JLabel("Sistema de Ventas e Inventario");
        sub.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        sub.setForeground(new Color(255, 255, 255, 180));
        sub.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel ver = new JLabel("v2.2");
        ver.setFont(new Font("Segoe UI", Font.BOLD, 11));
        ver.setForeground(new Color(0xB0BEC5));
        ver.setAlignmentX(Component.CENTER_ALIGNMENT);

        logoBox.add(iconLabel);
        logoBox.add(Box.createVerticalStrut(10));
        logoBox.add(titulo);
        logoBox.add(Box.createVerticalStrut(6));
        logoBox.add(sub);
        logoBox.add(Box.createVerticalStrut(8));
        logoBox.add(ver);
        izq.add(logoBox);

        JPanel der = new JPanel();
        der.setLayout(new BoxLayout(der, BoxLayout.Y_AXIS));
        der.setBackground(Color.WHITE);
        der.setBorder(new EmptyBorder(50, 45, 50, 45));

        JLabel hdr = new JLabel("Iniciar Sesión");
        hdr.setFont(new Font("Segoe UI", Font.BOLD, 26));
        hdr.setForeground(C_SIDEBAR);
        hdr.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel desc = new JLabel("Ingresa tus credenciales para continuar");
        desc.setFont(F_SMALL);
        desc.setForeground(C_TEXT_LIGHT);
        desc.setAlignmentX(Component.LEFT_ALIGNMENT);

        JTextField uField = campo("");
        uField.setAlignmentX(Component.LEFT_ALIGNMENT);
        uField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));

        JPasswordField pField = new JPasswordField();
        pField.setFont(F_BODY);
        pField.setBorder(BorderFactory.createCompoundBorder(
            new LineBorder(C_BORDER, 1, true),
            new EmptyBorder(8, 12, 8, 12)));
        pField.setAlignmentX(Component.LEFT_ALIGNMENT);
        pField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));

        JButton okBtn = btn("  INGRESAR  →", C_ACCENT);
        okBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
        okBtn.setMaximumSize(new Dimension(Integer.MAX_VALUE, 45));
        okBtn.setPreferredSize(new Dimension(300, 45));

        JLabel msg = new JLabel(" ");
        msg.setFont(F_SMALL);
        msg.setForeground(C_DANGER);
        msg.setAlignmentX(Component.LEFT_ALIGNMENT);

        ActionListener doLogin = e -> {
            String u = uField.getText().trim();
            String p = sha256(new String(pField.getPassword()));
            for (Object[] r : db.get("usuarios")) {
                if (r[0].equals(u) && r[1].equals(p) && r[3].equals("Activo")) {
                    usuario = (String) r[0];
                    rol = (String) r[2];
                    f.dispose();
                    abrir();
                    return;
                }
            }
            msg.setText("⚠ Usuario o contraseña incorrectos");
            pField.setText("");
            pField.requestFocus();
        };

        okBtn.addActionListener(doLogin);
        pField.addActionListener(doLogin);

        der.add(hdr);
        der.add(Box.createVerticalStrut(4));
        der.add(desc);
        der.add(Box.createVerticalStrut(30));
        der.add(new JLabel("Usuario (admin / vendedor)"));
        der.add(Box.createVerticalStrut(5));
        der.add(uField);
        der.add(Box.createVerticalStrut(14));
        der.add(new JLabel("Contraseña"));
        der.add(Box.createVerticalStrut(5));
        der.add(pField);
        der.add(Box.createVerticalStrut(20));
        der.add(okBtn);
        der.add(Box.createVerticalStrut(10));
        der.add(msg);

        f.setLayout(new GridLayout(1, 2));
        f.add(izq);
        f.add(der);
        f.setSize(820, 480);
        f.setLocationRelativeTo(null);
        f.setVisible(true);

        SwingUtilities.invokeLater(uField::requestFocus);
    }

    // ══════════════════════════════════════════════════════════════════
    //  VENTANA PRINCIPAL
    // ══════════════════════════════════════════════════════════════════
    static void abrir() {
        ventana = new JFrame("CastilloVentas v2.2 — Sistema de Ventas");
        ventana.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        sidebarPanel = new JPanel() {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                GradientPaint gp = new GradientPaint(0, 0, C_SIDEBAR, 0, getHeight(), new Color(0x1A1A5E));
                g2.setPaint(gp);
                g2.fillRect(0, 0, getWidth(), getHeight());
                g2.dispose();
            }
        };
        sidebarPanel.setLayout(new BoxLayout(sidebarPanel, BoxLayout.Y_AXIS));
        sidebarPanel.setPreferredSize(new Dimension(235, 0));

        JPanel logoPanel = new JPanel();
        logoPanel.setOpaque(false);
        logoPanel.setLayout(new BoxLayout(logoPanel, BoxLayout.Y_AXIS));
        logoPanel.setBorder(new EmptyBorder(24, 16, 16, 16));
        logoPanel.setMaximumSize(new Dimension(235, 100));

        JLabel sIcon = new JLabel("🏪  CastilloVentas");
        sIcon.setFont(new Font("Segoe UI Emoji", Font.BOLD, 17));
        sIcon.setForeground(Color.WHITE);
        sIcon.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel sUser = new JLabel("   " + usuario + "  •  " + rol);
        sUser.setFont(F_SMALL);
        sUser.setForeground(new Color(0xB0BEC5));
        sUser.setAlignmentX(Component.LEFT_ALIGNMENT);

        logoPanel.add(sIcon);
        logoPanel.add(Box.createVerticalStrut(4));
        logoPanel.add(sUser);
        sidebarPanel.add(logoPanel);

        JSeparator sep = new JSeparator();
        sep.setForeground(new Color(255, 255, 255, 40));
        sep.setMaximumSize(new Dimension(235, 2));
        sidebarPanel.add(sep);
        sidebarPanel.add(Box.createVerticalStrut(8));

        record MenuItem(String emoji, String label) {}
        List<MenuItem> items = new ArrayList<>(List.of(
            new MenuItem("📊", "Inicio"),
            new MenuItem("📦", "Productos"),
            new MenuItem("🚚", "Proveedores"),
            new MenuItem("👥", "Clientes"),
            new MenuItem("🛒", "Nueva Venta"),
            new MenuItem("📈", "Reportes")
        ));
        if ("Administrador".equals(rol)) {
            items.add(new MenuItem("💲", "Precios"));
            items.add(new MenuItem("💵", "Ventas Brutas/Netas"));
            items.add(new MenuItem("🔧", "Usuarios"));
        }
        items.add(new MenuItem("🚪", "Salir"));

        for (MenuItem item : items) {
            JButton b = new JButton(item.emoji + "  " + item.label) {
                @Override protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    Color bg = (btnActivo == this)
                        ? C_ACCENT
                        : getModel().isRollover() ? C_SIDEBAR_H : new Color(0, 0, 0, 0);
                    if (btnActivo == this || getModel().isRollover()) {
                        g2.setColor(bg);
                        g2.fillRoundRect(8, 2, getWidth() - 16, getHeight() - 4, 10, 10);
                    }
                    if (btnActivo == this) {
                        g2.setColor(Color.WHITE);
                        g2.fillRoundRect(0, 8, 4, getHeight() - 16, 4, 4);
                    }
                    g2.dispose();
                    super.paintComponent(g);
                }
            };
            b.setUI(new javax.swing.plaf.basic.BasicButtonUI());
            b.setFont(new Font("Segoe UI Emoji", Font.PLAIN, 14));
            b.setForeground(new Color(0xCFD8DC));
            b.setHorizontalAlignment(SwingConstants.LEFT);
            b.setFocusPainted(false);
            b.setContentAreaFilled(false);
            b.setBorderPainted(false);
            b.setBorder(new EmptyBorder(10, 20, 10, 10));
            b.setMaximumSize(new Dimension(235, 46));
            b.setCursor(new Cursor(Cursor.HAND_CURSOR));

            b.addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { b.setForeground(Color.WHITE); b.repaint(); }
                @Override public void mouseExited(MouseEvent e) {
                    b.setForeground(btnActivo == b ? Color.WHITE : new Color(0xCFD8DC));
                    b.repaint();
                }
            });

            b.addActionListener(e -> {
                if (item.label.equals("Salir")) {
                    int c = JOptionPane.showConfirmDialog(ventana, "¿Deseas cerrar sesión?", "Salir", JOptionPane.YES_NO_OPTION);
                    if (c != JOptionPane.YES_OPTION) return;
                    ventana.dispose();
                    login();
                } else {
                    if (btnActivo != null) {
                        btnActivo.setForeground(new Color(0xCFD8DC));
                        btnActivo.repaint();
                    }
                    btnActivo = b;
                    b.setForeground(Color.WHITE);
                    b.repaint();
                    ir(item.label);
                }
            });

            sidebarPanel.add(b);
        }
        sidebarPanel.add(Box.createVerticalGlue());

        JLabel pie = new JLabel("  v2.2 — Sistema de Ventas");
        pie.setFont(F_SMALL);
        pie.setForeground(new Color(255, 255, 255, 60));
        pie.setBorder(new EmptyBorder(10, 16, 14, 0));
        sidebarPanel.add(pie);

        centro = new JPanel(new BorderLayout());
        centro.setBackground(C_FONDO);

        ventana.add(sidebarPanel, BorderLayout.WEST);
        ventana.add(centro, BorderLayout.CENTER);
        ventana.setSize(1280, 760);
        ventana.setLocationRelativeTo(null);
        ventana.setExtendedState(JFrame.MAXIMIZED_BOTH);
        ventana.setVisible(true);

        ir("Inicio");
        for (Component c : sidebarPanel.getComponents()) {
            if (c instanceof JButton b2 && b2.getText().contains("Inicio")) {
                btnActivo = b2;
                b2.setForeground(Color.WHITE);
                b2.repaint();
                break;
            }
        }
    }

    static void ir(String m) {
        centro.removeAll();
        JPanel panel = switch (m) {
            case "Productos"           -> panelProductos();
            case "Proveedores"         -> panelProveedores();
            case "Clientes"            -> panelClientes();
            case "Usuarios"            -> panelUsuarios();
            case "Nueva Venta"         -> venta();
            case "Reportes"            -> reportes();
            case "Precios"             -> panelPrecios();
            case "Ventas Brutas/Netas" -> balanceVentas();
            default                    -> inicio();
        };
        centro.add(panel, BorderLayout.CENTER);
        centro.revalidate();
        centro.repaint();
    }

    // ══════════════════════════════════════════════════════════════════
    //  DASHBOARD DE INICIO
    // ══════════════════════════════════════════════════════════════════
    static JPanel inicio() {
        JPanel p = base("Panel de Control", "Bienvenido, " + usuario + " · " + LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM yyyy", new Locale("es"))));

        String hoy = LocalDate.now().toString(), mes = hoy.substring(0, 7);
        long vh = 0, vm = 0, tot = 0;
        int nv = 0;
        for (Object[] v : db.get("ventas")) {
            String fec = (String) v[1]; long t = (Long) v[3]; tot += t; nv++;
            if (fec.startsWith(hoy)) vh += t;
            if (fec.startsWith(mes)) vm += t;
        }
        long bajo = db.get("productos").stream().filter(r -> (Integer) r[4] <= 5).count();

        JPanel kpiPanel = new JPanel(new GridLayout(2, 4, 14, 14));
        kpiPanel.setOpaque(false);
        kpiPanel.setPreferredSize(new Dimension(0, 220));

        kpiPanel.add(tarjeta("Ventas de Hoy",     cop(vh),                          new Color(0x1565C0), "💰"));
        kpiPanel.add(tarjeta("Ventas del Mes",     cop(vm),                          new Color(0xB71C1C), "📅"));
        kpiPanel.add(tarjeta("Total Acumulado",    cop(tot),                         new Color(0x2E7D32), "📈"));
        kpiPanel.add(tarjeta("Ticket Promedio",    cop(nv == 0 ? 0 : tot / nv),      new Color(0x4527A0), "🎫"));
        kpiPanel.add(tarjeta("Productos",          "" + db.get("productos").size(),  new Color(0xE65100), "📦"));
        kpiPanel.add(tarjeta("Proveedores",        "" + db.get("proveedores").size(),new Color(0x00897B), "🚚"));
        kpiPanel.add(tarjeta("Stock Bajo ≤5",      "" + bajo,                        new Color(0xC62828), "⚠"));
        kpiPanel.add(tarjeta("N° de Ventas",       "" + nv,                          new Color(0x6A1B9A), "🛒"));

        JPanel graf = new JPanel() {
            @Override protected void paintComponent(Graphics g0) {
                super.paintComponent(g0);
                Graphics2D g = (Graphics2D) g0;
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

                long[] totals = new long[6];
                String[] etiquetas = new String[6];
                long maxVal = 1;
                YearMonth ahora = YearMonth.now();

                for (int i = 0; i < 6; i++) {
                    YearMonth ym = ahora.minusMonths(5 - i);
                    etiquetas[i] = ym.getMonth().getDisplayName(TextStyle.SHORT, new Locale("es"));
                    for (Object[] v : db.get("ventas"))
                        if (((String) v[1]).startsWith(ym.toString())) totals[i] += (Long) v[3];
                    maxVal = Math.max(maxVal, totals[i]);
                }

                int W = getWidth(), H = getHeight();
                int padL = 70, padR = 20, padT = 50, padB = 50;
                int chartW = W - padL - padR;
                int chartH = H - padT - padB;
                int barW = Math.max(1, chartW / 6);

                g.setFont(new Font("Segoe UI", Font.BOLD, 14));
                g.setColor(C_TEXT);
                g.drawString("📊  Ventas Comparativas — Últimos 6 Meses", padL, 30);

                g.setFont(F_SMALL);
                for (int i = 0; i <= 4; i++) {
                    int y = padT + chartH - (chartH * i / 4);
                    g.setColor(new Color(0xEEEEEE));
                    g.drawLine(padL, y, W - padR, y);
                    g.setColor(C_TEXT_LIGHT);
                    g.drawString(COP.format(maxVal * i / 4), 5, y + 4);
                }

                for (int i = 0; i < 6; i++) {
                    int alt = (int) ((double) chartH * totals[i] / maxVal);
                    int x = padL + i * barW + barW / 6;
                    int bw = barW * 2 / 3;
                    int y = padT + chartH - alt;

                    g.setColor(new Color(0, 0, 0, 20));
                    g.fillRoundRect(x + 3, y + 3, bw, alt, 8, 8);

                    Color c1 = i == 5 ? new Color(0x43A047) : C_ACCENT;
                    Color c2 = i == 5 ? new Color(0x81C784) : C_ACCENT2;
                    GradientPaint gp = new GradientPaint(x, y, c1, x, y + alt, c2);
                    g.setPaint(gp);
                    g.fillRoundRect(x, y, bw, alt, 8, 8);

                    if (totals[i] > 0) {
                        g.setFont(new Font("Segoe UI", Font.BOLD, 10));
                        g.setColor(C_TEXT);
                        String val = "$" + (totals[i] / 1000) + "K";
                        g.drawString(val, x + bw / 2 - g.getFontMetrics().stringWidth(val) / 2, y - 5);
                    }

                    g.setFont(F_BOLD);
                    g.setColor(i == 5 ? new Color(0x2E7D32) : C_TEXT);
                    int ew = g.getFontMetrics().stringWidth(etiquetas[i]);
                    g.drawString(etiquetas[i], x + bw / 2 - ew / 2, H - padB + 20);
                }
            }
        };
        graf.setBackground(Color.WHITE);
        graf.setBorder(BorderFactory.createCompoundBorder(
            new LineBorder(C_BORDER, 1, true),
            new EmptyBorder(5, 5, 5, 5)));

        JPanel alertas = new JPanel(new BorderLayout(0, 8));
        alertas.setBackground(Color.WHITE);
        alertas.setBorder(BorderFactory.createCompoundBorder(
            new LineBorder(new Color(0xFFCDD2), 1, true),
            new EmptyBorder(12, 14, 12, 14)));

        JLabel tAlert = new JLabel("⚠  Alertas de Stock Bajo (≤ 5 unidades)");
        tAlert.setFont(F_BOLD);
        tAlert.setForeground(C_DANGER);
        alertas.add(tAlert, BorderLayout.NORTH);

        JPanel listaAlerta = new JPanel();
        listaAlerta.setLayout(new BoxLayout(listaAlerta, BoxLayout.Y_AXIS));
        listaAlerta.setOpaque(false);

        List<Object[]> bajoStock = db.get("productos").stream()
            .filter(r -> (Integer) r[4] <= 5).toList();

        if (bajoStock.isEmpty()) {
            JLabel ok = new JLabel("  ✅  Todos los productos tienen stock suficiente");
            ok.setFont(F_BODY);
            ok.setForeground(C_SUCCESS);
            listaAlerta.add(ok);
        } else {
            for (Object[] pr : bajoStock) {
                JLabel item = new JLabel(String.format("  • %s  ─  Stock: %d  ─  %s",
                    pr[1], pr[4], pr[2]));
                item.setFont(F_BODY);
                item.setForeground(C_TEXT);
                listaAlerta.add(item);
            }
        }
        alertas.add(listaAlerta, BorderLayout.CENTER);

        JPanel bottom = new JPanel(new GridLayout(1, 2, 14, 0));
        bottom.setOpaque(false);
        bottom.add(graf);
        bottom.add(alertas);

        JPanel content = new JPanel(new BorderLayout(0, 14));
        content.setOpaque(false);
        content.add(kpiPanel, BorderLayout.NORTH);
        content.add(bottom, BorderLayout.CENTER);

        p.add(content, BorderLayout.CENTER);
        return p;
    }

    // ══════════════════════════════════════════════════════════════════
    //  CRUD PRODUCTOS Y GESTIÓN DE TIPOS
    // ══════════════════════════════════════════════════════════════════
    static JPanel panelProductos() {
        JPanel p = base("Gestión de Productos", "Administra tu catálogo de productos, precios mayoristas y tipos");
        List<Object[]> d = db.get("productos");

        String[] cols = {"ID", "Nombre", "Tipo", "Precio minorista", "Precio mayorista", "Stock"};
        boolean esAdmin = "Administrador".equals(rol);
        DefaultTableModel m = new DefaultTableModel(cols, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        JTable t = tabla(m);

        JTextField bus = campo("");
        bus.setPreferredSize(new Dimension(210, 36));

        JComboBox<String> filtroCat = new JComboBox<>();
        filtroCat.setFont(F_BODY);
        filtroCat.setPreferredSize(new Dimension(150, 36));

        List<Object[]> vis = new ArrayList<>();

        Runnable recargarCombosFiltro = () -> {
            String prev = (String) filtroCat.getSelectedItem();
            filtroCat.removeAllItems();
            filtroCat.addItem("Todas");
            for (Object[] cat : db.get("categorias")) filtroCat.addItem((String) cat[0]);
            if (prev != null) filtroCat.setSelectedItem(prev);
            if (filtroCat.getSelectedItem() == null) filtroCat.setSelectedIndex(0);
        };

        Runnable refrescar = () -> {
            m.setRowCount(0);
            vis.clear();
            String q = bus.getText().toLowerCase();
            String catSel = (String) filtroCat.getSelectedItem();
            for (Object[] r : d) {
                if (!Arrays.toString(Arrays.copyOf(r, 5)).toLowerCase().contains(q)) continue;
                if (catSel != null && !"Todas".equals(catSel) && !r[2].equals(catSel)) continue;
                vis.add(r);
                long may = r.length > 6 && r[6] instanceof Long ? (Long) r[6] : 0L;
                m.addRow(new Object[]{
                    r[0], r[1], r[2],
                    cop((Long) r[3]),
                    may > 0 ? cop(may) : "Igual minorista",
                    r[4]
                });
            }
        };

        Consumer<Object[]> formulario = fila -> {
            JDialog dlg = new JDialog(ventana, fila == null ? "Nuevo Producto" : "Editar Producto", true);
            dlg.setLayout(new BorderLayout());
            dlg.setSize(470, esAdmin ? 590 : 510);
            dlg.setLocationRelativeTo(ventana);

            JPanel form = new JPanel(new GridLayout(0, 1, 0, 9));
            form.setBorder(new EmptyBorder(18, 22, 10, 22));
            form.setBackground(Color.WHITE);

            JTextField nombre = campo("");
            nombre.setText(fila == null ? "" : (String) fila[1]);

            JComboBox<String> catCombo = new JComboBox<>();
            catCombo.setFont(F_BODY);
            for (Object[] c : db.get("categorias")) catCombo.addItem((String) c[0]);
            if (fila != null) catCombo.setSelectedItem(fila[2]);

            JButton btnNuevoTipo = btn("+ Tipo", new Color(0x2E7D32));
            btnNuevoTipo.setPreferredSize(new Dimension(105, 36));
            btnNuevoTipo.addActionListener(ev -> {
                String nt = pedirNuevoTipo(dlg);
                if (nt == null) return;
                boolean yaEsta = false;
                for (int k = 0; k < catCombo.getItemCount(); k++)
                    if (catCombo.getItemAt(k).equals(nt)) yaEsta = true;
                if (!yaEsta) catCombo.addItem(nt);
                recargarCombosFiltro.run();
                catCombo.setSelectedItem(nt);
            });
            JPanel catFila = new JPanel(new BorderLayout(8, 0));
            catFila.setOpaque(false);
            catFila.add(catCombo, BorderLayout.CENTER);
            catFila.add(btnNuevoTipo, BorderLayout.EAST);

            JTextField precioCompra = campo("");
            precioCompra.setText(fila == null ? "0" : String.valueOf(fila[5]));

            JTextField precio = campo("");
            precio.setText(fila == null ? "" : String.valueOf(fila[3]));

            JTextField precioMay = campo("");
            long mayActual = (fila != null && fila.length > 6 && fila[6] instanceof Long) ? (Long) fila[6] : 0L;
            precioMay.setText(String.valueOf(mayActual));

            JTextField stock = campo("");
            stock.setText(fila == null ? "" : String.valueOf(fila[4]));

            form.add(campoConLabel("Nombre del producto", nombre));
            form.add(campoConLabel("Tipo de producto", catFila));
            if (esAdmin) form.add(campoConLabel("Precio de compra (COP, sin puntos)", precioCompra));
            form.add(campoConLabel("Precio minorista / venta (COP, sin puntos)", precio));
            form.add(campoConLabel("Precio mayorista (COP, 0 = igual minorista)", precioMay));
            form.add(campoConLabel("Stock", stock));

            JPanel btnPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 12));
            btnPanel.setBackground(new Color(0xF5F5F5));
            btnPanel.setBorder(new MatteBorder(1, 0, 0, 0, C_BORDER));
            JButton cancelar = btn("Cancelar", C_TEXT_LIGHT);
            JButton guardar2 = btn("Guardar", C_ACCENT);
            btnPanel.add(cancelar);
            btnPanel.add(guardar2);

            cancelar.addActionListener(ev -> dlg.dispose());
            guardar2.addActionListener(ev -> {
                try {
                    String nom = nombre.getText().trim();
                    String cat = (String) catCombo.getSelectedItem();
                    long pr = Long.parseLong(precio.getText().trim());
                    long pm = precioMay.getText().trim().isEmpty() ? 0L : Long.parseLong(precioMay.getText().trim());
                    int st = Integer.parseInt(stock.getText().trim());
                    long pc = !esAdmin
                        ? (fila == null ? 0L : (Long) fila[5])
                        : (precioCompra.getText().trim().isEmpty() ? 0L : Long.parseLong(precioCompra.getText().trim()));
                    if (nom.isEmpty()) throw new Exception("El nombre no puede estar vacío.");
                    if (cat == null) throw new Exception("Crea o selecciona un tipo de producto.");
                    if (pr < 0 || pm < 0 || st < 0 || pc < 0) throw new Exception("Precios y stock no pueden ser negativos.");
                    if (pc > pr && pr > 0 && JOptionPane.showConfirmDialog(dlg,
                            "El precio minorista es MENOR que el de compra.\n¿Guardar de todas formas?",
                            "Revisar precios", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) != JOptionPane.YES_OPTION)
                        return;

                    Object[] nuevo = {fila == null ? sigId(d) : fila[0], nom, cat, pr, st, pc, pm};
                    if (fila == null) d.add(nuevo);
                    else d.set(d.indexOf(fila), nuevo);
                    guardar();
                    refrescar.run();
                    dlg.dispose();
                } catch (NumberFormatException ex) {
                    JOptionPane.showMessageDialog(dlg, "Los precios y el stock deben ser números enteros sin puntos.", "Error", JOptionPane.ERROR_MESSAGE);
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(dlg, ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
                }
            });

            dlg.add(form, BorderLayout.CENTER);
            dlg.add(btnPanel, BorderLayout.SOUTH);
            dlg.setVisible(true);
        };

        JButton btnNuevo    = btn("+ Nuevo Producto", new Color(0x2E7D32));
        JButton btnTipos    = btn("🏷 Gestionar Tipos", new Color(0x00897B));
        JButton btnEditar   = btn("✏ Editar",         C_ACCENT);
        JButton btnEliminar = btn("🗑 Eliminar",        C_DANGER);

        btnNuevo.addActionListener(e -> formulario.accept(null));
        btnTipos.addActionListener(e -> abrirDialogoGestionarTipos(ventana, () -> {
            recargarCombosFiltro.run();
            refrescar.run();
        }));
        btnEditar.addActionListener(e -> {
            int i = t.getSelectedRow();
            if (i < 0) { JOptionPane.showMessageDialog(ventana, "Selecciona un producto.", "Aviso", JOptionPane.INFORMATION_MESSAGE); return; }
            formulario.accept(vis.get(i));
        });
        btnEliminar.addActionListener(e -> {
            int i = t.getSelectedRow();
            if (i < 0) { JOptionPane.showMessageDialog(ventana, "Selecciona un producto.", "Aviso", JOptionPane.INFORMATION_MESSAGE); return; }
            int c = JOptionPane.showConfirmDialog(ventana, "¿Eliminar \"" + vis.get(i)[1] + "\"?", "Confirmar eliminación", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
            if (c == JOptionPane.YES_OPTION) { d.remove(vis.get(i)); guardar(); refrescar.run(); }
        });

        bus.addKeyListener(new KeyAdapter() { @Override public void keyReleased(KeyEvent e) { refrescar.run(); } });
        filtroCat.addActionListener(e -> refrescar.run());

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 5));
        top.setOpaque(false);
        top.add(new JLabel("🔍"));
        top.add(bus);
        top.add(new JLabel("Tipo:"));
        top.add(filtroCat);
        top.add(Box.createHorizontalStrut(8));
        top.add(btnNuevo);
        top.add(btnTipos);
        top.add(btnEditar);
        top.add(btnEliminar);

        JScrollPane scroll = new JScrollPane(t);
        scroll.setBorder(new LineBorder(C_BORDER));

        JPanel c = new JPanel(new BorderLayout(0, 10));
        c.setOpaque(false);
        c.add(top, BorderLayout.NORTH);
        c.add(scroll, BorderLayout.CENTER);

        p.add(c, BorderLayout.CENTER);
        recargarCombosFiltro.run();
        refrescar.run();
        return p;
    }

    // ══════════════════════════════════════════════════════════════════
    //  CRUD PROVEEDORES
    // ══════════════════════════════════════════════════════════════════
    static JPanel panelProveedores() {
        JPanel p = base("Gestión de Proveedores", "Registra proveedores, tipo de producto, cantidad, datos y descripciones");
        List<Object[]> d = db.get("proveedores");

        String[] cols = {"ID", "Proveedor", "Tipo de producto", "Cantidad", "NIT / Doc.", "Teléfono", "Correo", "Descripción"};
        DefaultTableModel m = new DefaultTableModel(cols, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        JTable t = tabla(m);
        t.getColumnModel().getColumn(0).setPreferredWidth(40);
        t.getColumnModel().getColumn(3).setPreferredWidth(75);
        t.getColumnModel().getColumn(7).setPreferredWidth(250);

        JTextField bus = campo("");
        bus.setPreferredSize(new Dimension(220, 36));

        JComboBox<String> filtroTipo = new JComboBox<>();
        filtroTipo.setFont(F_BODY);
        filtroTipo.setPreferredSize(new Dimension(150, 36));

        Runnable recargarFiltro = () -> {
            String prev = (String) filtroTipo.getSelectedItem();
            filtroTipo.removeAllItems();
            filtroTipo.addItem("Todos");
            for (Object[] c : db.get("categorias")) filtroTipo.addItem((String) c[0]);
            if (prev != null) filtroTipo.setSelectedItem(prev);
            if (filtroTipo.getSelectedItem() == null) filtroTipo.setSelectedIndex(0);
        };

        List<Object[]> vis = new ArrayList<>();
        Runnable refrescar = () -> {
            m.setRowCount(0);
            vis.clear();
            String q = bus.getText().toLowerCase();
            String tipoSel = (String) filtroTipo.getSelectedItem();
            for (Object[] r : d) {
                if (!Arrays.toString(r).toLowerCase().contains(q)) continue;
                if (tipoSel != null && !"Todos".equals(tipoSel) && !tipoSel.equals(r[2])) continue;
                vis.add(r);
                m.addRow(r);
            }
        };

        Consumer<Object[]> formulario = fila -> {
            JDialog dlg = new JDialog(ventana, fila == null ? "Nuevo Proveedor" : "Editar Proveedor", true);
            dlg.setLayout(new BorderLayout());
            dlg.setSize(480, 590);
            dlg.setLocationRelativeTo(ventana);

            JPanel form = new JPanel();
            form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
            form.setBorder(new EmptyBorder(18, 22, 12, 22));
            form.setBackground(Color.WHITE);

            JTextField nombre = campo("");
            nombre.setText(fila == null ? "" : String.valueOf(fila[1]));

            JComboBox<String> tipoCombo = new JComboBox<>();
            tipoCombo.setFont(F_BODY);
            for (Object[] c : db.get("categorias")) tipoCombo.addItem((String) c[0]);
            if (fila != null && fila[2] != null) tipoCombo.setSelectedItem(fila[2]);

            JButton btnNuevoTipo = btn("+ Tipo", new Color(0x2E7D32));
            btnNuevoTipo.setPreferredSize(new Dimension(105, 36));
            btnNuevoTipo.addActionListener(ev -> {
                String nt = pedirNuevoTipo(dlg);
                if (nt == null) return;
                boolean ya = false;
                for (int k = 0; k < tipoCombo.getItemCount(); k++)
                    if (tipoCombo.getItemAt(k).equals(nt)) ya = true;
                if (!ya) tipoCombo.addItem(nt);
                recargarFiltro.run();
                tipoCombo.setSelectedItem(nt);
            });
            JPanel tipoFila = new JPanel(new BorderLayout(8, 0));
            tipoFila.setOpaque(false);
            tipoFila.add(tipoCombo, BorderLayout.CENTER);
            tipoFila.add(btnNuevoTipo, BorderLayout.EAST);

            JTextField cantidad = campo("");
            cantidad.setText(fila == null ? "0" : String.valueOf(fila[3]));

            JTextField nit = campo("");
            nit.setText(fila == null ? "" : String.valueOf(fila[4]));

            JTextField tel = campo("");
            tel.setText(fila == null ? "" : String.valueOf(fila[5]));

            JTextField correo = campo("");
            correo.setText(fila == null ? "" : String.valueOf(fila[6]));

            JTextArea descr = new JTextArea(3, 25);
            descr.setFont(F_BODY);
            descr.setLineWrap(true);
            descr.setWrapStyleWord(true);
            descr.setBorder(new EmptyBorder(6, 8, 6, 8));
            descr.setText(fila == null ? "" : String.valueOf(fila[7]));
            JScrollPane descrScroll = new JScrollPane(descr);
            descrScroll.setBorder(new LineBorder(C_BORDER, 1, true));

            JComponent[] campos = {
                campoConLabel("Nombre del proveedor", nombre),
                campoConLabel("Tipo de producto", tipoFila),
                campoConLabel("Cantidad (unidades)", cantidad),
                campoConLabel("NIT / Documento", nit),
                campoConLabel("Teléfono / Datos de contacto", tel),
                campoConLabel("Correo electrónico", correo),
                campoConLabel("Descripción / notas", descrScroll)
            };
            for (int k = 0; k < campos.length; k++) {
                form.add(campos[k]);
                if (k < campos.length - 1) form.add(Box.createVerticalStrut(8));
            }

            JPanel btnPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 10));
            btnPanel.setBackground(new Color(0xF5F5F5));
            btnPanel.setBorder(new MatteBorder(1, 0, 0, 0, C_BORDER));
            JButton cancelar = btn("Cancelar", C_TEXT_LIGHT);
            JButton guardar2 = btn("Guardar", C_ACCENT);
            btnPanel.add(cancelar);
            btnPanel.add(guardar2);

            cancelar.addActionListener(ev -> dlg.dispose());
            guardar2.addActionListener(ev -> {
                try {
                    String nom = nombre.getText().trim();
                    String tp = (String) tipoCombo.getSelectedItem();
                    int cant = Integer.parseInt(cantidad.getText().trim());
                    if (nom.isEmpty()) throw new Exception("El nombre del proveedor es obligatorio.");
                    if (tp == null || tp.isBlank()) throw new Exception("Selecciona o crea un tipo de producto.");
                    if (cant < 0) throw new Exception("La cantidad no puede ser negativa.");

                    Object[] nuevo = {
                        fila == null ? sigId(d) : fila[0],
                        nom,
                        tp,
                        cant,
                        nit.getText().trim(),
                        tel.getText().trim(),
                        correo.getText().trim(),
                        descr.getText().trim()
                    };
                    if (fila == null) d.add(nuevo);
                    else d.set(d.indexOf(fila), nuevo);
                    guardar();
                    refrescar.run();
                    dlg.dispose();
                } catch (NumberFormatException ex) {
                    JOptionPane.showMessageDialog(dlg, "La cantidad debe ser un número entero.", "Error", JOptionPane.ERROR_MESSAGE);
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(dlg, ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
                }
            });

            dlg.add(new JScrollPane(form), BorderLayout.CENTER);
            dlg.add(btnPanel, BorderLayout.SOUTH);
            dlg.setVisible(true);
        };

        JButton btnNuevo    = btn("+ Nuevo Proveedor", new Color(0x2E7D32));
        JButton btnEditar   = btn("✏ Editar",          C_ACCENT);
        JButton btnEliminar = btn("🗑 Eliminar",         C_DANGER);

        btnNuevo.addActionListener(e -> formulario.accept(null));
        btnEditar.addActionListener(e -> {
            int i = t.getSelectedRow();
            if (i < 0) JOptionPane.showMessageDialog(ventana, "Selecciona un proveedor.", "Aviso", JOptionPane.INFORMATION_MESSAGE);
            else formulario.accept(vis.get(i));
        });
        btnEliminar.addActionListener(e -> {
            int i = t.getSelectedRow();
            if (i < 0) { JOptionPane.showMessageDialog(ventana, "Selecciona un proveedor.", "Aviso", JOptionPane.INFORMATION_MESSAGE); return; }
            if (JOptionPane.showConfirmDialog(ventana, "¿Eliminar al proveedor \"" + vis.get(i)[1] + "\"?", "Confirmar", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
                d.remove(vis.get(i));
                guardar();
                refrescar.run();
            }
        });

        bus.addKeyListener(new KeyAdapter() { @Override public void keyReleased(KeyEvent e) { refrescar.run(); } });
        filtroTipo.addActionListener(e -> refrescar.run());

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 5));
        top.setOpaque(false);
        top.add(new JLabel("🔍"));
        top.add(bus);
        top.add(new JLabel("Tipo:"));
        top.add(filtroTipo);
        top.add(Box.createHorizontalStrut(8));
        top.add(btnNuevo);
        top.add(btnEditar);
        top.add(btnEliminar);

        JPanel c = new JPanel(new BorderLayout(0, 10));
        c.setOpaque(false);
        c.add(top, BorderLayout.NORTH);
        c.add(new JScrollPane(t), BorderLayout.CENTER);
        p.add(c, BorderLayout.CENTER);

        recargarFiltro.run();
        refrescar.run();
        return p;
    }

    // ══════════════════════════════════════════════════════════════════
    //  CRUD CLIENTES
    // ══════════════════════════════════════════════════════════════════
    static JPanel panelClientes() {
        JPanel p = base("Gestión de Clientes", "Administra tu base de clientes minoristas y mayoristas");
        List<Object[]> d = db.get("clientes");
        String[] cols = {"ID", "Nombre", "Documento", "Teléfono", "Correo", "Tipo", "Descripción"};

        DefaultTableModel m = new DefaultTableModel(cols, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        JTable t = tabla(m);
        t.getColumnModel().getColumn(0).setPreferredWidth(40);
        t.getColumnModel().getColumn(6).setPreferredWidth(320);
        t.getColumnModel().getColumn(5).setCellRenderer(new DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable tb, Object v, boolean sel, boolean foc, int r, int c) {
                super.getTableCellRendererComponent(tb, v, sel, foc, r, c);
                setFont(F_BOLD);
                setForeground("Mayorista".equals(v) ? C_SUCCESS : C_ACCENT);
                return this;
            }
        });
        JTextField bus = campo("");
        bus.setPreferredSize(new Dimension(250, 36));

        JComboBox<String> filtroTipo = new JComboBox<>(new String[]{"Todos", "Minorista", "Mayorista"});
        filtroTipo.setFont(F_BODY);
        filtroTipo.setPreferredSize(new Dimension(130, 36));

        List<Object[]> vis = new ArrayList<>();
        Runnable refrescar = () -> {
            m.setRowCount(0); vis.clear();
            String q = bus.getText().toLowerCase();
            String tipoSel = (String) filtroTipo.getSelectedItem();
            for (Object[] r : d) {
                if (!Arrays.toString(r).toLowerCase().contains(q)) continue;
                if (!"Todos".equals(tipoSel) && !tipoSel.equals(r[6])) continue;
                vis.add(r);
                m.addRow(r);
            }
        };

        Consumer<Object[]> formulario = fila -> {
            JTextField nombre = campo(""); nombre.setText(fila == null ? "" : (String) fila[1]);
            JTextField doc    = campo(""); doc.setText(fila == null ? "" : (String) fila[2]);
            JTextField tel    = campo(""); tel.setText(fila == null ? "" : (String) fila[3]);
            JTextField email  = campo(""); email.setText(fila == null ? "" : (String) fila[4]);

            JComboBox<String> tipoCombo = new JComboBox<>(new String[]{"Minorista", "Mayorista"});
            tipoCombo.setFont(F_BODY);
            if (fila != null) tipoCombo.setSelectedItem(fila[6]);

            JTextArea descr = new JTextArea(3, 25);
            descr.setFont(F_BODY);
            descr.setLineWrap(true);
            descr.setWrapStyleWord(true);
            descr.setBorder(new EmptyBorder(6, 8, 6, 8));
            descr.setText(fila == null ? "" : (String) fila[5]);
            JScrollPane descrScroll = new JScrollPane(descr);
            descrScroll.setBorder(new LineBorder(C_BORDER, 1, true));

            JPanel form = new JPanel();
            form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
            form.setBorder(new EmptyBorder(20, 24, 20, 24));
            form.setBackground(Color.WHITE);
            JComponent[] campos = {
                campoConLabel("Nombre completo", nombre),
                campoConLabel("Número de documento", doc),
                campoConLabel("Teléfono", tel),
                campoConLabel("Correo electrónico", email),
                campoConLabel("Tipo de cliente", tipoCombo),
                campoConLabel("Descripción / notas del cliente", descrScroll)
            };
            for (int k = 0; k < campos.length; k++) {
                form.add(campos[k]);
                if (k < campos.length - 1) form.add(Box.createVerticalStrut(10));
            }

            int res = JOptionPane.showConfirmDialog(ventana, form, fila == null ? "Nuevo Cliente" : "Editar Cliente", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (res != JOptionPane.OK_OPTION) return;
            try {
                String nom = nombre.getText().trim(), dc = doc.getText().trim();
                String tl = tel.getText().trim(), em = email.getText().trim();
                if (nom.isEmpty() || dc.isEmpty()) throw new Exception();
                Object[] nuevo = {fila == null ? sigId(d) : fila[0], nom, dc, tl, em,
                                  descr.getText().trim(), tipoCombo.getSelectedItem()};
                if (fila == null) d.add(nuevo);
                else d.set(d.indexOf(fila), nuevo);
                guardar(); refrescar.run();
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(ventana, "Nombre y documento son obligatorios.", "Error", JOptionPane.ERROR_MESSAGE);
            }
        };

        JButton btnNuevo    = btn("+ Nuevo Cliente", new Color(0x2E7D32));
        JButton btnEditar   = btn("✏ Editar",         C_ACCENT);
        JButton btnEliminar = btn("🗑 Eliminar",        C_DANGER);

        btnNuevo.addActionListener(e -> formulario.accept(null));
        btnEditar.addActionListener(e -> { int i = t.getSelectedRow(); if (i < 0) JOptionPane.showMessageDialog(ventana, "Selecciona un cliente."); else formulario.accept(vis.get(i)); });
        btnEliminar.addActionListener(e -> {
            int i = t.getSelectedRow();
            if (i < 0) { JOptionPane.showMessageDialog(ventana, "Selecciona un cliente."); return; }
            if (JOptionPane.showConfirmDialog(ventana, "¿Eliminar a \"" + vis.get(i)[1] + "\"?", "Confirmar", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
                d.remove(vis.get(i)); guardar(); refrescar.run();
            }
        });

        bus.addKeyListener(new KeyAdapter() { @Override public void keyReleased(KeyEvent e) { refrescar.run(); } });
        filtroTipo.addActionListener(e -> refrescar.run());

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 5));
        top.setOpaque(false);
        top.add(new JLabel("🔍")); top.add(bus);
        top.add(new JLabel("Tipo:")); top.add(filtroTipo);
        top.add(Box.createHorizontalStrut(10));
        top.add(btnNuevo); top.add(btnEditar); top.add(btnEliminar);

        JPanel c = new JPanel(new BorderLayout(0, 10)); c.setOpaque(false);
        c.add(top, BorderLayout.NORTH);
        c.add(new JScrollPane(t), BorderLayout.CENTER);
        p.add(c, BorderLayout.CENTER);
        refrescar.run();
        return p;
    }

    // ══════════════════════════════════════════════════════════════════
    //  CRUD USUARIOS
    // ══════════════════════════════════════════════════════════════════
    static JPanel panelUsuarios() {
        JPanel p = base("Gestión de Usuarios", "Solo el administrador puede gestionar usuarios");
        List<Object[]> d = db.get("usuarios");
        String[] cols = {"Usuario", "Contraseña (hash)", "Rol", "Estado"};
        DefaultTableModel m = new DefaultTableModel(cols, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        JTable t = tabla(m);

        Runnable refrescar = () -> {
            m.setRowCount(0);
            for (Object[] r : d)
                m.addRow(new Object[]{r[0], "●●●●●●●●", r[2], r[3]});
        };

        Consumer<Object[]> formulario = fila -> {
            JTextField user   = campo(""); user.setText(fila == null ? "" : (String) fila[0]);
            JPasswordField pass = new JPasswordField();
            pass.setFont(F_BODY);
            pass.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(C_BORDER, 1, true), new EmptyBorder(8, 12, 8, 12)));

            String[] roles = {"Administrador", "Vendedor"};
            JComboBox<String> rolCombo = new JComboBox<>(roles);
            rolCombo.setFont(F_BODY);
            if (fila != null) rolCombo.setSelectedItem(fila[2]);

            String[] estados = {"Activo", "Inactivo"};
            JComboBox<String> estCombo = new JComboBox<>(estados);
            estCombo.setFont(F_BODY);
            if (fila != null) estCombo.setSelectedItem(fila[3]);

            JPanel form = new JPanel(new GridLayout(0, 1, 0, 10));
            form.setBorder(new EmptyBorder(20, 24, 20, 24));
            form.setBackground(Color.WHITE);
            form.add(campoConLabel("Nombre de usuario", user));
            form.add(campoConLabel("Nueva contraseña" + (fila != null ? " (dejar vacío = sin cambio)" : ""), pass));
            form.add(campoConLabel("Rol", rolCombo));
            form.add(campoConLabel("Estado", estCombo));

            int res = JOptionPane.showConfirmDialog(ventana, form, fila == null ? "Nuevo Usuario" : "Editar Usuario", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (res != JOptionPane.OK_OPTION) return;

            String u = user.getText().trim();
            String pw = new String(pass.getPassword()).trim();
            if (u.isEmpty()) { JOptionPane.showMessageDialog(ventana, "El usuario es obligatorio."); return; }
            if (fila == null && pw.isEmpty()) { JOptionPane.showMessageDialog(ventana, "La contraseña es obligatoria para nuevos usuarios."); return; }

            String hashPw = pw.isEmpty() ? (String) fila[1] : sha256(pw);
            Object[] nuevo = {u, hashPw, rolCombo.getSelectedItem(), estCombo.getSelectedItem()};
            if (fila == null) d.add(nuevo);
            else d.set(d.indexOf(fila), nuevo);
            guardar(); refrescar.run();
        };

        JButton btnNuevo    = btn("+ Nuevo Usuario", new Color(0x2E7D32));
        JButton btnEditar   = btn("✏ Editar",         C_ACCENT);
        JButton btnEliminar = btn("🗑 Eliminar",        C_DANGER);

        btnNuevo.addActionListener(e -> formulario.accept(null));
        btnEditar.addActionListener(e -> { int i = t.getSelectedRow(); if (i < 0) JOptionPane.showMessageDialog(ventana, "Selecciona un usuario."); else formulario.accept(d.get(i)); });
        btnEliminar.addActionListener(e -> {
            int i = t.getSelectedRow();
            if (i < 0) { JOptionPane.showMessageDialog(ventana, "Selecciona un usuario."); return; }
            if (d.get(i)[0].equals(usuario)) { JOptionPane.showMessageDialog(ventana, "No puedes eliminarte a ti mismo."); return; }
            if (JOptionPane.showConfirmDialog(ventana, "¿Eliminar usuario \"" + d.get(i)[0] + "\"?", "Confirmar", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
                d.remove(i); guardar(); refrescar.run();
            }
        });

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 5));
        top.setOpaque(false);
        top.add(btnNuevo); top.add(btnEditar); top.add(btnEliminar);

        JPanel c = new JPanel(new BorderLayout(0, 10)); c.setOpaque(false);
        c.add(top, BorderLayout.NORTH);
        c.add(new JScrollPane(t), BorderLayout.CENTER);
        p.add(c, BorderLayout.CENTER);
        refrescar.run();
        return p;
    }

    // ══════════════════════════════════════════════════════════════════
    //  NUEVA VENTA CON PRECIO MAYORISTA AUTOMÁTICO Y DESCUENTOS
    // ══════════════════════════════════════════════════════════════════
    static JPanel venta() {
        JPanel p = base("Registrar Nueva Venta", "Cobra automáticamente precio minorista o mayorista según el cliente");
        List<Object[]> prods = db.get("productos");
        List<Object[]> clientes = db.get("clientes");
        List<Object[]> carro = new ArrayList<>();

        JComboBox<String> cliCombo = new JComboBox<>();
        cliCombo.addItem("Cliente general [Minorista]");
        cliCombo.setFont(F_BODY);
        for (Object[] c : clientes) {
            String tCli = c.length > 6 && c[6] != null ? String.valueOf(c[6]) : "Minorista";
            cliCombo.addItem(c[1] + " (" + c[2] + ") [" + tCli + "]");
        }

        JLabel lblTipoCliente = new JLabel("Tarifa: Minorista");
        lblTipoCliente.setFont(F_BOLD);
        lblTipoCliente.setForeground(C_ACCENT);

        JComboBox<String> proCombo = new JComboBox<>();
        proCombo.setFont(F_BODY);

        Runnable refrescarComboProductos = () -> {
            int idxCli = cliCombo.getSelectedIndex();
            String tipoCli = "Minorista";
            if (idxCli > 0 && idxCli - 1 < clientes.size()) {
                Object[] c = clientes.get(idxCli - 1);
                if (c.length > 6 && c[6] != null) tipoCli = String.valueOf(c[6]);
            }
            boolean esMay = "Mayorista".equalsIgnoreCase(tipoCli);
            lblTipoCliente.setText(esMay ? "Tarifa: MAYORISTA" : "Tarifa: Minorista");
            lblTipoCliente.setForeground(esMay ? C_SUCCESS : C_ACCENT);

            int prevProd = proCombo.getSelectedIndex();
            proCombo.removeAllItems();
            for (Object[] r : prods) {
                long pu = precioParaCliente(r, tipoCli);
                proCombo.addItem(r[1] + " — " + cop(pu) + " [stock: " + r[4] + "]");
            }
            if (prevProd >= 0 && prevProd < proCombo.getItemCount()) {
                proCombo.setSelectedIndex(prevProd);
            }
        };

        JSpinner cantSpin = new JSpinner(new SpinnerNumberModel(1, 1, 9999, 1));
        ((JSpinner.DefaultEditor) cantSpin.getEditor()).getTextField().setFont(F_BODY);

        Integer[] descuentos = {0, 5, 10, 15, 20, 25, 30};
        JComboBox<Integer> descCombo = new JComboBox<>(descuentos);
        descCombo.setFont(F_BODY);
        descCombo.setRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean s, boolean f) {
                super.getListCellRendererComponent(l, v, i, s, f);
                setText(v + "%");
                return this;
            }
        });

        DefaultTableModel m = new DefaultTableModel(
            new String[]{"Producto", "Cant.", "P. Unitario", "Desc. %", "Subtotal"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        JTable tablaCarrito = tabla(m);

        JLabel lblSub   = new JLabel("Subtotal: $0");   lblSub.setFont(F_BODY);
        JLabel lblDesc  = new JLabel("Descuento: $0");  lblDesc.setFont(F_BODY); lblDesc.setForeground(C_SUCCESS);
        JLabel lblIva   = new JLabel("IVA (19%): $0");  lblIva.setFont(F_BODY);  lblIva.setForeground(C_WARNING);
        JLabel lblTotal = new JLabel("TOTAL: $0");      lblTotal.setFont(new Font("Segoe UI", Font.BOLD, 20)); lblTotal.setForeground(C_SUCCESS);

        long[] totalFinal = {0};
        long[] desg = {0, 0, 0, 0};

        Runnable calcular = () -> {
            m.setRowCount(0);
            long subRaw = 0, descTotal = 0, costoTotal = 0;
            for (Object[] item : carro) {
                long precio = (Long) item[2];
                int cant = (Integer) item[1];
                int desc = (Integer) item[3];
                long sub = precio * cant;
                long descAmt = sub * desc / 100;
                long subConDesc = sub - descAmt;
                subRaw += sub;
                descTotal += descAmt;
                costoTotal += (Long) item[4] * cant;
                m.addRow(new Object[]{item[0], cant, cop(precio), desc + "%", cop(subConDesc)});
            }
            long subConDesc = subRaw - descTotal;
            long iva = Math.round(subConDesc * 0.19);
            totalFinal[0] = subConDesc + iva;
            desg[0] = subRaw; desg[1] = descTotal; desg[2] = iva; desg[3] = costoTotal;

            lblSub.setText("Subtotal bruto: " + cop(subRaw));
            lblDesc.setText("Descuento total: -" + cop(descTotal));
            lblIva.setText("IVA (19%): +" + cop(iva));
            lblTotal.setText("TOTAL: " + cop(totalFinal[0]));
        };

        cliCombo.addActionListener(e -> {
            refrescarComboProductos.run();
            int idxCli = cliCombo.getSelectedIndex();
            String tipoCli = "Minorista";
            if (idxCli > 0 && idxCli - 1 < clientes.size()) {
                Object[] c = clientes.get(idxCli - 1);
                if (c.length > 6 && c[6] != null) tipoCli = String.valueOf(c[6]);
            }
            for (Object[] item : carro) {
                for (Object[] pr : prods) {
                    if (pr[1].equals(item[0])) {
                        item[2] = precioParaCliente(pr, tipoCli);
                        break;
                    }
                }
            }
            calcular.run();
        });

        JButton btnAdd    = btn("+ Agregar al Carrito", C_ACCENT);
        JButton btnQuitar = btn("✕ Quitar", C_DANGER);
        JButton btnCobrar = btn("💰 COBRAR VENTA", C_SUCCESS);

        btnAdd.addActionListener(e -> {
            if (prods.isEmpty()) return;
            int idxProd = proCombo.getSelectedIndex();
            if (idxProd < 0 || idxProd >= prods.size()) return;
            Object[] pr = prods.get(idxProd);
            int q = (Integer) cantSpin.getValue();
            int desc = (Integer) descCombo.getSelectedItem();

            int idxCli = cliCombo.getSelectedIndex();
            String tipoCli = "Minorista";
            if (idxCli > 0 && idxCli - 1 < clientes.size()) {
                Object[] c = clientes.get(idxCli - 1);
                if (c.length > 6 && c[6] != null) tipoCli = String.valueOf(c[6]);
            }
            long pu = precioParaCliente(pr, tipoCli);

            Object[] ex = null;
            for (Object[] r : carro) if (r[0].equals(pr[1])) { ex = r; break; }
            int ya = ex == null ? 0 : (Integer) ex[1];

            if (ya + q > (Integer) pr[4]) {
                JOptionPane.showMessageDialog(ventana, "Stock insuficiente. Disponible: " + pr[4], "Sin stock", JOptionPane.WARNING_MESSAGE);
                return;
            }
            if (ex == null) carro.add(new Object[]{pr[1], q, pu, desc, pr[5], pr[0]});
            else { ex[1] = ya + q; ex[2] = pu; ex[3] = desc; }
            calcular.run();
        });

        btnQuitar.addActionListener(e -> {
            int i = tablaCarrito.getSelectedRow();
            if (i >= 0) { carro.remove(i); calcular.run(); }
        });

        btnCobrar.addActionListener(e -> {
            if (carro.isEmpty()) { JOptionPane.showMessageDialog(ventana, "El carrito está vacío.", "Aviso", JOptionPane.INFORMATION_MESSAGE); return; }
            StringBuilder det = new StringBuilder();
            ArrayList<Object[]> itemsSnapshot = new ArrayList<>();
            for (Object[] item : carro) {
                for (Object[] pr : prods)
                    if (pr[1].equals(item[0])) pr[4] = (Integer) pr[4] - (Integer) item[1];
                det.append(item[1]).append("x ").append(item[0]).append("; ");
                itemsSnapshot.add(Arrays.copyOf(item, item.length));
            }
            int descGlobal = carro.stream().mapToInt(r -> (Integer) r[3]).max().orElse(0);
            String cliente = (String) cliCombo.getSelectedItem();
            db.get("ventas").add(new Object[]{
                sigId(db.get("ventas")),
                LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")),
                cliente,
                totalFinal[0],
                det.toString(),
                descGlobal,
                desg[0], desg[1], desg[2], desg[3],
                itemsSnapshot
            });
            guardar();
            JOptionPane.showMessageDialog(ventana,
                "✅  Venta registrada exitosamente\n\nTotal cobrado: " + cop(totalFinal[0]) + "\nCliente: " + cliente,
                "Venta Completada", JOptionPane.INFORMATION_MESSAGE);
            ir("Nueva Venta");
        });

        JPanel selPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 5));
        selPanel.setOpaque(false);
        selPanel.setBorder(BorderFactory.createCompoundBorder(
            new LineBorder(C_BORDER), new EmptyBorder(10, 10, 10, 10)));

        selPanel.add(new JLabel("Cliente:")); selPanel.add(cliCombo);
        selPanel.add(lblTipoCliente);
        selPanel.add(new JLabel("  Producto:")); selPanel.add(proCombo);
        selPanel.add(new JLabel("  Cant.:")); selPanel.add(cantSpin);
        selPanel.add(new JLabel("  Desc.:")); selPanel.add(descCombo);
        selPanel.add(Box.createHorizontalStrut(6)); selPanel.add(btnAdd);

        JPanel totalesPanel = new JPanel(new GridLayout(0, 1, 0, 4));
        totalesPanel.setOpaque(false);
        totalesPanel.setBorder(new EmptyBorder(10, 0, 0, 0));
        totalesPanel.add(lblSub);
        totalesPanel.add(lblDesc);
        totalesPanel.add(lblIva);
        totalesPanel.add(lblTotal);

        JPanel accionesPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        accionesPanel.setOpaque(false);
        accionesPanel.add(btnQuitar);
        accionesPanel.add(btnCobrar);

        JPanel bottomPanel = new JPanel(new BorderLayout(0, 8));
        bottomPanel.setOpaque(false);
        bottomPanel.add(accionesPanel, BorderLayout.WEST);
        bottomPanel.add(totalesPanel, BorderLayout.EAST);

        JPanel ventaContent = new JPanel(new BorderLayout(0, 10));
        ventaContent.setOpaque(false);
        ventaContent.add(selPanel, BorderLayout.NORTH);
        ventaContent.add(new JScrollPane(tablaCarrito), BorderLayout.CENTER);
        ventaContent.add(bottomPanel, BorderLayout.SOUTH);

        p.add(ventaContent, BorderLayout.CENTER);
        refrescarComboProductos.run();
        calcular.run();
        return p;
    }

    // ══════════════════════════════════════════════════════════════════
    //  PRECIOS DE COMPRA, VENTA MINORISTA Y MAYORISTA
    // ══════════════════════════════════════════════════════════════════
    static JPanel panelPrecios() {
        JPanel p = base("Precios de Compra, Minorista y Mayorista",
            "Ganancia unitaria = precio minorista − precio de compra  ·  Mayorista = tarifa aplicada a clientes mayoristas");
        List<Object[]> d = db.get("productos");

        String[] cols = {"ID", "Producto", "Tipo", "Precio compra", "Precio minorista", "Precio mayorista", "Ganancia unit.", "Margen", "Stock"};
        DefaultTableModel m = new DefaultTableModel(cols, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        JTable t = tabla(m);
        t.getColumnModel().getColumn(0).setPreferredWidth(40);
        t.getColumnModel().getColumn(1).setPreferredWidth(190);
        t.getColumnModel().getColumn(8).setPreferredWidth(60);
        t.getColumnModel().getColumn(7).setPreferredWidth(70);
        t.getColumnModel().getColumn(7).setCellRenderer(new DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable tb, Object v, boolean sel, boolean foc, int r, int c) {
                super.getTableCellRendererComponent(tb, v, sel, foc, r, c);
                String x = String.valueOf(v);
                setFont(F_BOLD);
                setForeground(x.startsWith("-") ? C_DANGER : x.equals("—") ? C_TEXT_LIGHT : C_SUCCESS);
                return this;
            }
        });

        JTextField bus = campo("");
        bus.setPreferredSize(new Dimension(220, 36));
        JLabel resumen = new JLabel();
        resumen.setFont(new Font("Segoe UI", Font.BOLD, 14));
        resumen.setForeground(C_ACCENT);

        List<Object[]> vis = new ArrayList<>();
        Runnable refrescar = () -> {
            m.setRowCount(0); vis.clear();
            String q = bus.getText().toLowerCase();
            long invCosto = 0, invVenta = 0;
            int sinCosto = 0;
            for (Object[] r : d) {
                long venta = (Long) r[3], compra = (Long) r[5];
                long may = r.length > 6 && r[6] instanceof Long ? (Long) r[6] : 0L;
                int stock = (Integer) r[4];
                if (compra == 0) sinCosto++;
                else invCosto += compra * stock;
                invVenta += venta * stock;
                if (!Arrays.toString(Arrays.copyOf(r, 5)).toLowerCase().contains(q)) continue;
                vis.add(r);
                String compraTxt = compra == 0 ? "Sin definir" : cop(compra);
                String mayTxt = may > 0 ? cop(may) : "Igual minorista";
                String gan = compra == 0 ? "—" : cop(venta - compra);
                String mar = (compra == 0 || venta == 0) ? "—"
                    : String.format("%.1f%%", (venta - compra) * 100.0 / venta);
                m.addRow(new Object[]{r[0], r[1], r[2], compraTxt, cop(venta), mayTxt, gan, mar, r[4]});
            }
            resumen.setText("  Inventario a costo: " + cop(invCosto) + "   |   Inventario minorista: " + cop(invVenta)
                + (sinCosto > 0 ? "   |   ⚠ " + sinCosto + " producto(s) sin precio de compra" : ""));
        };

        JButton btnEditar = btn("✏ Editar precios", C_ACCENT);
        btnEditar.addActionListener(e -> {
            int i = t.getSelectedRow();
            if (i < 0) { JOptionPane.showMessageDialog(ventana, "Selecciona un producto.", "Aviso", JOptionPane.INFORMATION_MESSAGE); return; }
            Object[] fila = vis.get(i);
            long mayAct = fila.length > 6 && fila[6] instanceof Long ? (Long) fila[6] : 0L;
            JTextField fCompra = campo(""); fCompra.setText(String.valueOf(fila[5]));
            JTextField fVenta  = campo(""); fVenta.setText(String.valueOf(fila[3]));
            JTextField fMay    = campo(""); fMay.setText(String.valueOf(mayAct));

            JPanel form = new JPanel(new GridLayout(0, 1, 0, 10));
            form.setBorder(new EmptyBorder(20, 24, 20, 24));
            form.setBackground(Color.WHITE);
            form.add(new JLabel("Producto: " + fila[1]));
            form.add(campoConLabel("Precio de compra (COP, sin puntos)", fCompra));
            form.add(campoConLabel("Precio minorista (COP, sin puntos)", fVenta));
            form.add(campoConLabel("Precio mayorista (COP, 0 = igual minorista)", fMay));

            int res = JOptionPane.showConfirmDialog(ventana, form, "Editar precios", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (res != JOptionPane.OK_OPTION) return;
            try {
                long pc = Long.parseLong(fCompra.getText().trim());
                long pv = Long.parseLong(fVenta.getText().trim());
                long pm = Long.parseLong(fMay.getText().trim());
                if (pc < 0 || pv < 0 || pm < 0) throw new NumberFormatException();
                if (pc > pv && JOptionPane.showConfirmDialog(ventana,
                        "El precio minorista es MENOR que el de compra.\n¿Guardar de todas formas?",
                        "Revisar precios", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) != JOptionPane.YES_OPTION)
                    return;
                Object[] actualizado = Arrays.copyOf(fila, 7);
                actualizado[5] = pc;
                actualizado[3] = pv;
                actualizado[6] = pm;
                d.set(d.indexOf(fila), actualizado);
                guardar(); refrescar.run();
            } catch (NumberFormatException ex) {
                JOptionPane.showMessageDialog(ventana, "Escribe números enteros positivos, sin puntos ni comas.", "Error", JOptionPane.ERROR_MESSAGE);
            }
        });
        bus.addKeyListener(new KeyAdapter() { @Override public void keyReleased(KeyEvent e) { refrescar.run(); } });

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 5));
        top.setOpaque(false);
        top.add(new JLabel("🔍")); top.add(bus); top.add(btnEditar);

        JPanel norte = new JPanel(new BorderLayout());
        norte.setOpaque(false);
        norte.add(top, BorderLayout.NORTH);
        norte.add(resumen, BorderLayout.SOUTH);

        JPanel c = new JPanel(new BorderLayout(0, 10)); c.setOpaque(false);
        c.add(norte, BorderLayout.NORTH);
        c.add(new JScrollPane(t), BorderLayout.CENTER);
        p.add(c, BorderLayout.CENTER);
        refrescar.run();
        return p;
    }

    // ══════════════════════════════════════════════════════════════════
    //  VENTAS BRUTAS Y NETAS + EXPORTACIÓN CSV
    // ══════════════════════════════════════════════════════════════════
    static JPanel balanceVentas() {
        JPanel p = base("Ventas Brutas y Netas",
            "Bruta = precio × cantidad  ·  Neta = bruta − descuentos  ·  Total cobrado = neta + IVA  ·  Utilidad = neta − costo");
        List<Object[]> ventas = db.get("ventas");

        JTextField desde = campo(""); desde.setPreferredSize(new Dimension(120, 34));
        desde.setToolTipText("yyyy-MM-dd");
        JTextField hasta = campo(""); hasta.setPreferredSize(new Dimension(120, 34));
        hasta.setToolTipText("yyyy-MM-dd");

        String[] cols = {"N°", "Fecha", "Cliente", "V. Bruta", "Descuento", "V. Neta", "IVA", "Total cobrado", "Costo", "Utilidad"};
        DefaultTableModel m = new DefaultTableModel(cols, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        JTable t = tabla(m);
        t.getColumnModel().getColumn(0).setPreferredWidth(40);
        t.getColumnModel().getColumn(1).setPreferredWidth(130);
        t.getColumnModel().getColumn(2).setPreferredWidth(170);

        JPanel kpi = new JPanel(new GridLayout(2, 4, 14, 14));
        kpi.setOpaque(false);
        kpi.setPreferredSize(new Dimension(0, 200));

        JLabel nota = new JLabel(" ");
        nota.setFont(F_SMALL);
        nota.setForeground(C_WARNING);

        final long[] resumenBalance = new long[8];

        Runnable actualizar = () -> {
            String dStr = desde.getText().trim(), hStr = hasta.getText().trim();
            String fmt = "\\d{4}-\\d{2}-\\d{2}";
            if ((!dStr.isEmpty() && !dStr.matches(fmt)) || (!hStr.isEmpty() && !hStr.matches(fmt))) {
                JOptionPane.showMessageDialog(ventana, "Escribe las fechas como año-mes-día, por ejemplo 2026-11-27.", "Fecha inválida", JOptionPane.WARNING_MESSAGE);
                return;
            }
            m.setRowCount(0);
            long bruta = 0, desc = 0, iva = 0, costo = 0, netaConCosto = 0;
            int n = 0, sinCosto = 0;
            for (int i = ventas.size() - 1; i >= 0; i--) {
                Object[] v = ventas.get(i);
                String fec = (String) v[1];
                if (!dStr.isEmpty() && fec.compareTo(dStr) < 0) continue;
                if (!hStr.isEmpty() && fec.compareTo(hStr + "z") > 0) continue;
                long[] g = desglose(v);
                long neta = g[0] - g[1];
                n++;
                bruta += g[0]; desc += g[1]; iva += g[2];
                if (g[4] == 1) { costo += g[3]; netaConCosto += neta; } else sinCosto++;
                m.addRow(new Object[]{v[0], v[1], v[2], COP.format(g[0]), COP.format(g[1]), COP.format(neta), COP.format(g[2]), COP.format((Long) v[3]),
                    g[4] == 1 ? COP.format(g[3]) : "—", g[4] == 1 ? COP.format(neta - g[3]) : "—"});
            }
            long neta = bruta - desc;
            long utilidad = netaConCosto - costo;
            String margen = netaConCosto == 0 ? "—" : String.format("%.1f%%", utilidad * 100.0 / netaConCosto);

            resumenBalance[0] = bruta;
            resumenBalance[1] = desc;
            resumenBalance[2] = neta;
            resumenBalance[3] = iva;
            resumenBalance[4] = neta + iva;
            resumenBalance[5] = costo;
            resumenBalance[6] = utilidad;
            resumenBalance[7] = n;

            kpi.removeAll();
            kpi.add(tarjeta("Ventas brutas",    COP.format(bruta),      new Color(0x1565C0), "💰"));
            kpi.add(tarjeta("Descuentos",       "-" + COP.format(desc), new Color(0xE65100), "🏷"));
            kpi.add(tarjeta("Ventas netas",     COP.format(neta),       new Color(0x2E7D32), "✅"));
            kpi.add(tarjeta("IVA cobrado",      COP.format(iva),        new Color(0x6A1B9A), "🧾"));
            kpi.add(tarjeta("Total cobrado",    COP.format(neta + iva), new Color(0x4527A0), "💵"));
            kpi.add(tarjeta("Costo productos",  COP.format(costo),      new Color(0x455A64), "📦"));
            kpi.add(tarjeta("Utilidad",         COP.format(utilidad),   new Color(0x00695C), "📈"));
            kpi.add(tarjeta("Margen utilidad",  margen,               new Color(0xC62828), "%"));
            kpi.revalidate(); kpi.repaint();

            nota.setText(sinCosto == 0 ? " " :
                "  ⚠ " + sinCosto + " venta(s) antigua(s) no tienen costo registrado: su bruta/neta se reconstruye del total y no entran en costo ni utilidad.");
        };

        JButton btnFiltrar = btn("🔍 Filtrar", C_ACCENT);
        JButton btnHoy     = btn("Hoy", C_ACCENT2);
        JButton btnMes     = btn("Este mes", C_ACCENT2);
        JButton btnTodo    = btn("Todo", C_TEXT_LIGHT);
        JButton btnCSV     = btn("📥 Exportar Balance CSV", new Color(0x00897B));

        btnFiltrar.addActionListener(e -> actualizar.run());
        btnHoy.addActionListener(e -> { desde.setText(LocalDate.now().toString()); hasta.setText(LocalDate.now().toString()); actualizar.run(); });
        btnMes.addActionListener(e -> {
            desde.setText(LocalDate.now().withDayOfMonth(1).toString());
            hasta.setText(LocalDate.now().toString());
            actualizar.run();
        });
        btnTodo.addActionListener(e -> { desde.setText(""); hasta.setText(""); actualizar.run(); });

        btnCSV.addActionListener(e -> {
            JFileChooser fc = new JFileChooser();
            fc.setSelectedFile(new File("balance_ventas_" + LocalDate.now() + ".csv"));
            if (fc.showSaveDialog(ventana) != JFileChooser.APPROVE_OPTION) return;
            try {
                StringBuilder sb = new StringBuilder();
                sb.append("RESUMEN BALANCE\n");
                sb.append("Concepto;Valor COP\n");
                sb.append("Ventas mostradas;").append(resumenBalance[7]).append('\n');
                sb.append("Ventas brutas;").append(resumenBalance[0]).append('\n');
                sb.append("Descuentos;").append(resumenBalance[1]).append('\n');
                sb.append("Ventas netas;").append(resumenBalance[2]).append('\n');
                sb.append("IVA cobrado;").append(resumenBalance[3]).append('\n');
                sb.append("Total cobrado;").append(resumenBalance[4]).append('\n');
                sb.append("Costo productos;").append(resumenBalance[5]).append('\n');
                sb.append("Utilidad;").append(resumenBalance[6]).append('\n');
                sb.append("\nDETALLE DE VENTAS\n");
                sb.append("N°;Fecha;Cliente;Venta Bruta;Descuento;Venta Neta;IVA;Total Cobrado;Costo;Utilidad\n");
                for (int r = 0; r < m.getRowCount(); r++) {
                    for (int c = 0; c < m.getColumnCount(); c++) {
                        if (c > 0) sb.append(';');
                        sb.append(escaparCsv(m.getValueAt(r, c)));
                    }
                    sb.append('\n');
                }
                Files.write(fc.getSelectedFile().toPath(), sb.toString().getBytes(StandardCharsets.UTF_8));
                JOptionPane.showMessageDialog(ventana, "✅ Balance exportado a CSV correctamente.", "Exportado", JOptionPane.INFORMATION_MESSAGE);
            } catch (IOException ex) {
                JOptionPane.showMessageDialog(ventana, "No se pudo guardar el archivo CSV.", "Error", JOptionPane.ERROR_MESSAGE);
            }
        });

        JPanel filtros = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 5));
        filtros.setOpaque(false);
        filtros.add(new JLabel("Desde:")); filtros.add(desde);
        filtros.add(new JLabel("Hasta:")); filtros.add(hasta);
        filtros.add(btnFiltrar); filtros.add(btnHoy); filtros.add(btnMes); filtros.add(btnTodo);
        filtros.add(btnCSV);

        JPanel norte = new JPanel(new BorderLayout(0, 10));
        norte.setOpaque(false);
        norte.add(filtros, BorderLayout.NORTH);
        norte.add(kpi, BorderLayout.CENTER);
        norte.add(nota, BorderLayout.SOUTH);

        JPanel c = new JPanel(new BorderLayout(0, 10)); c.setOpaque(false);
        c.add(norte, BorderLayout.NORTH);
        c.add(new JScrollPane(t), BorderLayout.CENTER);
        p.add(c, BorderLayout.CENTER);
        actualizar.run();
        return p;
    }

    // ══════════════════════════════════════════════════════════════════
    //  REPORTES: HISTORIAL, GANANCIA POR PRODUCTO Y POR CLIENTE
    // ══════════════════════════════════════════════════════════════════
    @SuppressWarnings("unchecked")
    static JPanel reportes() {
        JPanel p = base("Reportes y Ganancias", "Historial de ventas, ganancia por producto y ganancia por cliente");
        List<Object[]> ventas = db.get("ventas");

        JTextField desde = campo(""); desde.setPreferredSize(new Dimension(120, 34));
        desde.setToolTipText("yyyy-MM-dd");
        JTextField hasta = campo(""); hasta.setPreferredSize(new Dimension(120, 34));
        hasta.setToolTipText("yyyy-MM-dd");
        JTextField busCliente = campo(""); busCliente.setPreferredSize(new Dimension(160, 34));

        DefaultTableModel mHist = new DefaultTableModel(
            new String[]{"N°", "Fecha", "Cliente", "Desc. %", "Total", "Detalle"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        JTable tHist = tabla(mHist);
        tHist.getColumnModel().getColumn(5).setPreferredWidth(300);

        DefaultTableModel mProd = new DefaultTableModel(
            new String[]{"Producto", "Unidades vendidas", "Venta neta", "Costo estimado", "Ganancia"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        JTable tProd = tabla(mProd);

        DefaultTableModel mCli = new DefaultTableModel(
            new String[]{"Cliente", "N° Ventas", "Total cobrado", "Venta neta", "Costo estimado", "Ganancia"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        JTable tCli = tabla(mCli);

        long[] sumaTotal = {0};
        List<Object[]> visFiltradas = new ArrayList<>();

        JLabel lblResumen = new JLabel();
        lblResumen.setFont(new Font("Segoe UI", Font.BOLD, 15));
        lblResumen.setForeground(C_ACCENT);

        Runnable actualizar = () -> {
            mHist.setRowCount(0);
            mProd.setRowCount(0);
            mCli.setRowCount(0);
            visFiltradas.clear();
            sumaTotal[0] = 0;

            String desdeStr = desde.getText().trim();
            String hastaStr = hasta.getText().trim();
            String cliFiltro = busCliente.getText().toLowerCase();

            Map<String, long[]> porCliente = new LinkedHashMap<>();
            Map<String, long[]> porProducto = new LinkedHashMap<>();

            for (int i = ventas.size() - 1; i >= 0; i--) {
                Object[] v = ventas.get(i);
                String fec = String.valueOf(v[1]);
                String cliente = String.valueOf(v[2]);

                if (!desdeStr.isEmpty() && fec.compareTo(desdeStr) < 0) continue;
                if (!hastaStr.isEmpty() && fec.compareTo(hastaStr + "z") > 0) continue;
                if (!cliFiltro.isEmpty() && !cliente.toLowerCase().contains(cliFiltro)) continue;

                visFiltradas.add(v);
                long totalV = v[3] instanceof Long ? (Long) v[3] : 0L;
                sumaTotal[0] += totalV;
                int desc = v.length > 5 && v[5] instanceof Integer ? (Integer) v[5] : 0;
                mHist.addRow(new Object[]{v[0], v[1], v[2], desc + "%", cop(totalV), v[4]});

                long[] g = desglose(v);
                long netaVenta = g[0] - g[1];
                long costoVenta = g[4] == 1 ? g[3] : 0L;
                long ganVenta = netaVenta - costoVenta;

                long[] cStats = porCliente.computeIfAbsent(cliente, k -> new long[5]);
                cStats[0] += 1;
                cStats[1] += totalV;
                cStats[2] += netaVenta;
                cStats[3] += costoVenta;
                cStats[4] += ganVenta;

                if (v.length >= 11 && v[10] instanceof List<?> itemsList) {
                    for (Object obj : itemsList) {
                        if (obj instanceof Object[] it && it.length >= 5) {
                            String pNom = String.valueOf(it[0]);
                            int cant = it[1] instanceof Integer ? (Integer) it[1] : 0;
                            long pu = it[2] instanceof Long ? (Long) it[2] : 0L;
                            int dPct = it[3] instanceof Integer ? (Integer) it[3] : 0;
                            long cu = it[4] instanceof Long ? (Long) it[4] : 0L;

                            long brutoItem = pu * cant;
                            long netaItem = brutoItem - (brutoItem * dPct / 100);
                            long costoItem = cu * cant;
                            long ganItem = netaItem - costoItem;

                            long[] pStats = porProducto.computeIfAbsent(pNom, k -> new long[4]);
                            pStats[0] += cant;
                            pStats[1] += netaItem;
                            pStats[2] += costoItem;
                            pStats[3] += ganItem;
                        }
                    }
                }
            }

            for (Map.Entry<String, long[]> entry : porProducto.entrySet()) {
                long[] s = entry.getValue();
                mProd.addRow(new Object[]{entry.getKey(), s[0], cop(s[1]), cop(s[2]), cop(s[3])});
            }

            for (Map.Entry<String, long[]> entry : porCliente.entrySet()) {
                long[] s = entry.getValue();
                mCli.addRow(new Object[]{entry.getKey(), s[0], cop(s[1]), cop(s[2]), cop(s[3]), cop(s[4])});
            }

            lblResumen.setText("  Ventas mostradas: " + visFiltradas.size() + "   |   Total: " + cop(sumaTotal[0]));
        };

        JButton btnFiltrar = btn("🔍 Filtrar", C_ACCENT);
        JButton btnLimpiar = btn("✕ Limpiar", C_TEXT_LIGHT);
        JButton btnCSV     = btn("📥 Exportar CSV", new Color(0x00897B));

        btnFiltrar.addActionListener(e -> actualizar.run());
        btnLimpiar.addActionListener(e -> { desde.setText(""); hasta.setText(""); busCliente.setText(""); actualizar.run(); });

        btnCSV.addActionListener(e -> {
            JFileChooser fc = new JFileChooser();
            fc.setSelectedFile(new File("reporte_ventas_" + LocalDate.now() + ".csv"));
            if (fc.showSaveDialog(ventana) != JFileChooser.APPROVE_OPTION) return;
            try {
                StringBuilder sb = new StringBuilder("N°;Fecha;Cliente;Descuento%;Total COP;Detalle\n");
                for (Object[] v : visFiltradas) {
                    int desc = v.length > 5 && v[5] instanceof Integer ? (Integer) v[5] : 0;
                    sb.append(escaparCsv(v[0])).append(';')
                      .append(escaparCsv(v[1])).append(';')
                      .append(escaparCsv(v[2])).append(';')
                      .append(desc).append("%;")
                      .append(v[3]).append(';')
                      .append(escaparCsv(v[4])).append('\n');
                }
                Files.write(fc.getSelectedFile().toPath(), sb.toString().getBytes(StandardCharsets.UTF_8));
                JOptionPane.showMessageDialog(ventana, "✅ Reporte exportado correctamente.", "Exportado", JOptionPane.INFORMATION_MESSAGE);
            } catch (IOException ex) {
                JOptionPane.showMessageDialog(ventana, "No se pudo guardar el archivo.", "Error", JOptionPane.ERROR_MESSAGE);
            }
        });

        JPanel filtros = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 5));
        filtros.setOpaque(false);
        filtros.add(new JLabel("Desde:")); filtros.add(desde);
        filtros.add(new JLabel("Hasta:")); filtros.add(hasta);
        filtros.add(new JLabel("Cliente:")); filtros.add(busCliente);
        filtros.add(btnFiltrar); filtros.add(btnLimpiar);
        filtros.add(Box.createHorizontalStrut(12)); filtros.add(lblResumen);

        JPanel acciones = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 5));
        acciones.setOpaque(false);
        acciones.add(btnCSV);

        JPanel topPanel = new JPanel(new BorderLayout());
        topPanel.setOpaque(false);
        topPanel.add(filtros, BorderLayout.NORTH);
        topPanel.add(acciones, BorderLayout.SOUTH);

        JTabbedPane tabs = new JTabbedPane();
        tabs.setFont(F_BOLD);
        tabs.addTab("📋 Historial de Ventas", new JScrollPane(tHist));
        tabs.addTab("📦 Ganancia por Producto", new JScrollPane(tProd));
        tabs.addTab("👥 Ganancia por Cliente", new JScrollPane(tCli));

        JPanel c = new JPanel(new BorderLayout(0, 10)); c.setOpaque(false);
        c.add(topPanel, BorderLayout.NORTH);
        c.add(tabs, BorderLayout.CENTER);

        p.add(c, BorderLayout.CENTER);
        actualizar.run();
        return p;
    }

    // ══════════════════════════════════════════════════════════════════
    //  MAIN
    // ══════════════════════════════════════════════════════════════════
    public static void main(String[] args) {
        System.setProperty("awt.useSystemAAFontSettings", "on");
        System.setProperty("swing.aatext", "true");

        try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); }
        catch (Exception ignored) {}

        UIManager.put("Label.font", F_BODY);
        UIManager.put("Button.font", F_BOLD);
        UIManager.put("TextField.font", F_BODY);
        UIManager.put("ComboBox.font", F_BODY);
        UIManager.put("Table.font", F_BODY);
        UIManager.put("TableHeader.font", F_BOLD);
        UIManager.put("OptionPane.messageFont", F_BODY);
        UIManager.put("OptionPane.buttonFont", F_BOLD);

        cargar();
        SwingUtilities.invokeLater(CastilloVentas::login);
    }
}
