import java.nio.file.*; import java.util.*;
public class Prueba { public static void main(String[] a) throws Exception {
  for (String raiz : a) try (var s = Files.walk(Path.of(raiz))) { for (Path p : (Iterable<Path>) s.filter(Files::isRegularFile)::iterator) {
    String n = p.getFileName().toString(); if (!app.winipdf.Formato.Companion.quiza(n)) { System.out.println("ignora   " + n); continue; }
    byte[] b; try (var i = Files.newInputStream(p)) { b = i.readNBytes(65536); }
    System.out.println(app.winipdf.Formato.Companion.detectar(b, n) + "\t" + n); } }
  var l = new ArrayList<>(List.of("p10.jpg","p2.jpg","P1.jpg","p02b.jpg","cap 2/1.jpg","cap 10/1.jpg","p99999999999999999999.jpg","portada.jpg"));
  l.sort(app.winipdf.FormatoKt.getOrdenNatural()); System.out.println(l);
  var r = new Random(1); var x = new ArrayList<String>(); for (int i=0;i<3000;i++){ var q=new StringBuilder(); for(int k=0;k<r.nextInt(6);k++) q.append("a01B2 ".charAt(r.nextInt(6))); x.add(q.toString()); }
  x.sort(app.winipdf.FormatoKt.getOrdenNatural()); System.out.println("orden coherente");
}}
