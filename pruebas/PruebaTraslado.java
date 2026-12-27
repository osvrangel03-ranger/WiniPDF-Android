import app.winipdf.Traslado; import java.io.*; import java.nio.file.*; import java.util.*;
/** Que mover y copiar nunca pierdan ni encimen archivos. */
public class PruebaTraslado {
  static void si(boolean b, String q) { System.out.println((b ? "bien  " : "MAL   ") + q); if (!b) System.exit(1); }
  public static void main(String[] a) throws Exception {
    var T = Traslado.INSTANCE; File r = Files.createTempDirectory("wini").toFile(), o = new File(r, "origen"), d = new File(r, "coleccion"); o.mkdir(); d.mkdir();
    byte[] x = new byte[3_000_000]; new Random(1).nextBytes(x); File f = new File(o, "Mi libro.v2.pdf"); Files.write(f.toPath(), x); f.setLastModified(1_600_000_000_000L);
    File c = T.copiar(() -> { try { return new FileInputStream(f); } catch (IOException e) { throw new UncheckedIOException(e); } }, d, f.getName(), f.length(), f.lastModified());
    si(f.exists() && Arrays.equals(Files.readAllBytes(c.toPath()), x) && c.lastModified() == f.lastModified(), "copiar deja el original y conserva la fecha");
    File m = T.mover(f, d); si(!f.exists() && m.getName().equals("Mi libro.v2 (1).pdf") && Arrays.equals(Files.readAllBytes(m.toPath()), x) && c.exists(), "mover no pisa al que ya estaba");
    File g = new File(o, "otro.pdf"); Files.write(g.toPath(), x); boolean cayo = false;
    try { T.copiar(() -> new ByteArrayInputStream(x, 0, 1000), d, g.getName(), g.length(), 0); } catch (Exception e) { cayo = true; }
    si(cayo && g.exists() && !new File(d, "otro.pdf").exists() && d.list().length == 2, "copia cortada: avisa, no deja restos y el original sigue");
    cayo = false; try { T.mover(g, new File(r, "no existe")); } catch (Exception e) { cayo = true; } si(cayo && g.exists(), "carpeta desaparecida: el original sigue");
    si(T.limpiarNombre(" ../Cómics: \"Mar/vel\"? ").equals("Cómics   Mar vel") && T.limpiarNombre("...").isEmpty(), "nombres limpios: [" + T.limpiarNombre(" ../Cómics: \"Mar/vel\"? ") + "]");
    File h = new File(o, "sin punto"); h.createNewFile(); new File(d, "sin punto").createNewFile(); si(T.mover(h, d).getName().equals("sin punto (1)"), "nombre sin extensión");
  }
}
