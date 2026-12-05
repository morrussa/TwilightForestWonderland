package dev.twilightwonderland.combat.naga;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class NagaSpasmTest {
    @Test void contractionsAreShortSeparatedAndDeterministic(){
        NagaSpasm a=new NagaSpasm(981),b=new NagaSpasm(981);List<Integer> rests=new ArrayList<>();
        int active=0,pause=0,run=0;
        for(int tick=0;tick<2000;tick++){
            assertEquals(a.offset(tick,4),b.offset(tick,4));
            if(a.active(tick)){
                if(run==0){rests.add(pause);pause=0;}active++;run++;
                assertTrue(run<=10,"No continuous sine-wave motion");
            }else{run=0;pause++;assertEquals(0,a.offset(tick,4).lengthSqr());}
        }
        assertTrue(active>70&&active<350);assertTrue(new HashSet<>(rests).size()>5,"Rest intervals must vary");
        assertTrue(rests.stream().skip(1).allMatch(n->n>=24),"A quiet timer separates contractions");
    }
    @Test void reloadAndIndependentFragmentsDoNotShareAClock(){
        NagaSpasm old=new NagaSpasm(42),different=new NagaSpasm(43);
        boolean differs=false;
        for(int tick=0;tick<600;tick++){
            var value=old.offset(tick,3);assertEquals(value,new NagaSpasm(42).offset(tick,3));
            differs|=!value.equals(different.offset(tick,3));
            assertTrue(value.length()<.6);
        }
        assertTrue(differs);
    }
}
