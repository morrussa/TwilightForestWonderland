package dev.twilightwonderland.combat.naga;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class NagaRemnantLedgerTest {
    @Test void allSurvivorsRemainOutstandingAcrossSaveAndLoad(){
        var ledger=new NagaRemnantLedger();UUID boss=UUID.randomUUID(),a=UUID.randomUUID(),b=UUID.randomUUID(),player=UUID.randomUUID();
        ledger.put(boss,a,40,60);ledger.put(boss,b,30,30);ledger.credit(boss,player);
        var restored=NagaRemnantLedger.load(ledger.save(new CompoundTag()));
        assertEquals(2,restored.remaining(boss));assertEquals(70,restored.health(boss));
        assertEquals(90,restored.maximum(boss));assertTrue(restored.players(boss).contains(player));
        restored.remove(boss,a);assertEquals(1,restored.remaining(boss));assertEquals(30,restored.health(boss));
        restored.remove(boss,b);assertEquals(0,restored.remaining(boss));
        restored.finish(boss);assertTrue(restored.players(boss).isEmpty());
    }
    @Test void splittingReplacesOneLivingChainWithTwo(){
        var ledger=new NagaRemnantLedger();UUID boss=UUID.randomUUID(),old=UUID.randomUUID(),a=UUID.randomUUID(),b=UUID.randomUUID();
        ledger.put(boss,old,90,90);ledger.put(boss,a,30,30);ledger.put(boss,b,45,45);ledger.remove(boss,old);
        assertEquals(2,ledger.remaining(boss));assertEquals(75,ledger.health(boss));
        assertFalse(ledger.contains(boss,old));
    }
}
