package dev.memit.app;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class OverlayGeneratorTest {
    private OverlayGenerator.Overlay at(int roll){return new OverlayGenerator(new Random(){boolean first=true;@Override public int nextInt(int bound){if(first){first=false;assertEquals(100,bound);return roll;}return 0;}}).generate();}
    @Test public void allBoundaryModesHaveRequiredComponents(){
        for(int roll:new int[]{0,39}){var value=at(roll);assertEquals(OverlayGenerator.Type.TEXT_ONLY,value.type);assertNotNull(value.text);assertNull(value.emoji);}
        for(int roll:new int[]{40,79}){var value=at(roll);assertEquals(OverlayGenerator.Type.TEXT_AND_EMOJI,value.type);assertNotNull(value.text);assertNotNull(value.emoji);}
        for(int roll:new int[]{80,99}){var value=at(roll);assertEquals(OverlayGenerator.Type.EMOJI_ONLY,value.type);assertNull(value.text);assertNotNull(value.emoji);}
    }
    @Test public void completeDictionariesHaveNoAccidentalDuplicates(){
        assertEquals(116,OverlayGenerator.phrases().size());
        assertEquals(OverlayGenerator.phrases().size(),new HashSet<>(OverlayGenerator.phrases()).size());
        assertEquals(55,OverlayGenerator.emojis().size());
        assertEquals(55,new HashSet<>(OverlayGenerator.emojis()).size());
        assertTrue(OverlayGenerator.phrases().containsAll(Arrays.asList("приемлемо","ситуация штатная","обстановка","я в шоке","жиза")));
        assertTrue(OverlayGenerator.emojis().containsAll(Arrays.asList("🗿","☠️","👁️","🥴")));
    }
    @Test public void seededDrawsUseAllThreeProbabilityBands(){
        OverlayGenerator generator=new OverlayGenerator(new Random(42));int[] counts=new int[3];
        for(int i=0;i<100_000;i++){var value=generator.generate();counts[value.type.ordinal()]++;if(value.text!=null)assertTrue(OverlayGenerator.phrases().contains(value.text));if(value.emoji!=null)assertTrue(OverlayGenerator.emojis().contains(value.emoji));}
        assertTrue(Math.abs(counts[0]-40_000)<600);assertTrue(Math.abs(counts[1]-40_000)<600);assertTrue(Math.abs(counts[2]-20_000)<600);
    }
}
