package dev.memit;

import org.junit.jupiter.api.Test;
import java.awt.Font;
import java.nio.file.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.*;

class ImpactGlyphTest {
 @Test void localImpactCoversUppercaseCyrillic() throws Exception {
  Path path=Path.of("fonts/Impact.ttf");assumeTrue(Files.isRegularFile(path));
  Font impact=Font.createFont(Font.TRUETYPE_FONT,path.toFile());
  assertEquals(-1,impact.canDisplayUpTo("ПРИЕМЛЕМО СИТУАЦИЯ ШТАТНАЯ ЖИЗА"));
 }
}
