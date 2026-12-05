package dev.twilightwonderland.combat.naga;

import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.*;

/** World-owned encounter accounting: an unloaded remnant never counts as a defeated remnant. */
public final class NagaRemnantLedger extends SavedData {
    public record Health(float current,float maximum){}
    private final Map<UUID,Map<UUID,Health>> encounters=new HashMap<>();
    private final Map<UUID,Set<UUID>> players=new HashMap<>();
    public static NagaRemnantLedger get(ServerLevel level){
        return level.getDataStorage().computeIfAbsent(NagaRemnantLedger::load,NagaRemnantLedger::new,"wonderland_naga_remnants");
    }
    public void put(UUID owner,UUID part,float health,float maximum){
        Health value=new Health(Math.max(0,health),Math.max(1,maximum));
        if(!value.equals(encounters.computeIfAbsent(owner,k->new HashMap<>()).put(part,value)))setDirty();
    }
    public boolean contains(UUID owner,UUID part){return encounters.getOrDefault(owner,Map.of()).containsKey(part);}
    public int remaining(UUID owner){return encounters.getOrDefault(owner,Map.of()).size();}
    public float health(UUID owner){return (float)encounters.getOrDefault(owner,Map.of()).values().stream().mapToDouble(Health::current).sum();}
    public float maximum(UUID owner){return (float)encounters.getOrDefault(owner,Map.of()).values().stream().mapToDouble(Health::maximum).sum();}
    public void remove(UUID owner,UUID part){if(encounters.getOrDefault(owner,Map.of()).containsKey(part)){encounters.get(owner).remove(part);setDirty();}}
    public void credit(UUID owner,UUID player){if(players.computeIfAbsent(owner,k->new HashSet<>()).add(player))setDirty();}
    public Set<UUID> players(UUID owner){return Set.copyOf(players.getOrDefault(owner,Set.of()));}
    public void finish(UUID owner){encounters.remove(owner);players.remove(owner);setDirty();}
    public static NagaRemnantLedger load(CompoundTag tag){
        var ledger=new NagaRemnantLedger();
        for(var entry:tag.getList("Encounters",10)){
            CompoundTag row=(CompoundTag)entry;if(!row.hasUUID("Owner"))continue;
            UUID owner=row.getUUID("Owner");
            ledger.encounters.put(owner,new HashMap<>());
            for(var piece:row.getList("Parts",10)){
                CompoundTag p=(CompoundTag)piece;
                if(p.hasUUID("Id")&&Float.isFinite(p.getFloat("Health"))&&Float.isFinite(p.getFloat("Maximum")))
                    ledger.put(owner,p.getUUID("Id"),p.getFloat("Health"),p.getFloat("Maximum"));
            }
            for(var player:row.getList("Players",10)){
                CompoundTag p=(CompoundTag)player;if(p.hasUUID("Id"))ledger.credit(owner,p.getUUID("Id"));
            }
        }
        return ledger;
    }
    @Override public CompoundTag save(CompoundTag tag){
        ListTag groups=new ListTag();
        encounters.forEach((owner,parts)->{
            CompoundTag row=new CompoundTag();row.putUUID("Owner",owner);ListTag pieces=new ListTag();
            parts.forEach((id,h)->{CompoundTag p=new CompoundTag();p.putUUID("Id",id);p.putFloat("Health",h.current);p.putFloat("Maximum",h.maximum);pieces.add(p);});
            row.put("Parts",pieces);ListTag attackers=new ListTag();
            for(UUID id:players(owner)){CompoundTag p=new CompoundTag();p.putUUID("Id",id);attackers.add(p);}
            row.put("Players",attackers);groups.add(row);
        });
        tag.put("Encounters",groups);return tag;
    }
}
