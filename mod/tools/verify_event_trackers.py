#!/usr/bin/env python3
# SPDX-License-Identifier: LGPL-3.0-only
# Copyright (C) 2026 MineAgent
"""Compile real event trackers against isolated Java stubs; requires JDK 25.

Run from any directory: python3 mod/tools/verify_event_trackers.py
No Minecraft installation, Gradle, network, or production-file changes needed.
This verifies tracker logic, not actual packet dispatch or Mixin injection.
"""
from pathlib import Path
import json
import subprocess
import tempfile

STUBS = {
    "net/minecraft/resources/Identifier.java": """
package net.minecraft.resources;
public record Identifier(String value) { public String toString() { return value; } }
""",
    "net/minecraft/core/Holder.java": """
package net.minecraft.core;
public record Holder<T>(T value) {}
""",
    "net/minecraft/core/registries/BuiltInRegistries.java": """
package net.minecraft.core.registries;
import net.minecraft.resources.Identifier;
public class BuiltInRegistries {
 public static final Registry ITEM = new Registry(), MOB_EFFECT = new Registry();
 public static class Registry {
  public Identifier getKey(Object value) { return new Identifier(value.toString()); }
 }
}
""",
    "net/minecraft/world/entity/EquipmentSlot.java": """
package net.minecraft.world.entity;
public enum EquipmentSlot {
 MAINHAND, OFFHAND, HEAD, CHEST, LEGS, FEET, BODY, SADDLE;
 public String getName() { return name().toLowerCase(java.util.Locale.ROOT); }
}
""",
    "net/minecraft/world/entity/EntityEvent.java": """
package net.minecraft.world.entity;
public class EntityEvent {
 public static final byte MAINHAND_BREAK=47, OFFHAND_BREAK=48, HEAD_BREAK=49,
 CHEST_BREAK=50, LEGS_BREAK=51, FEET_BREAK=52, BODY_BREAK=65, SADDLE_BREAK=68;
}
""",
    "net/minecraft/world/item/ItemStack.java": """
package net.minecraft.world.item;
public record ItemStack(String item) {
 public boolean isEmpty() { return item == null; }
 public String getItem() { return item; }
}
""",
    "net/minecraft/world/effect/MobEffectInstance.java": """
package net.minecraft.world.effect;
public class MobEffectInstance {
 public int amplifier, duration;
 public boolean ambient, visible, icon;
 public MobEffectInstance(int a, int d, boolean am, boolean v, boolean i) {
  amplifier=a; duration=d; ambient=am; visible=v; icon=i;
 }
 public int getAmplifier() { return amplifier; }
 public int getDuration() { return duration; }
 public boolean isAmbient() { return ambient; }
 public boolean isVisible() { return visible; }
 public boolean showIcon() { return icon; }
}
""",
    "net/minecraft/world/entity/LivingEntity.java": """
package net.minecraft.world.entity;
import java.util.*;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
public class LivingEntity {
 public final Map<EquipmentSlot, ItemStack> items = new EnumMap<>(EquipmentSlot.class);
 public final Map<Holder<String>, MobEffectInstance> effects = new HashMap<>();
 public int getId() { return 7; }
 public ItemStack getItemBySlot(EquipmentSlot slot) {
  return items.getOrDefault(slot, new ItemStack(null));
 }
 public MobEffectInstance getEffect(Holder<String> effect) { return effects.get(effect); }
}
""",
    "net/minecraft/client/Minecraft.java": """
package net.minecraft.client;
import net.minecraft.world.entity.LivingEntity;
public class Minecraft { public Object level; public LivingEntity player; }
""",
    "net/minecraft/network/protocol/game/ClientboundUpdateMobEffectPacket.java": """
package net.minecraft.network.protocol.game;
import net.minecraft.core.Holder;
public record ClientboundUpdateMobEffectPacket(int entity, Holder<String> effect,
 int amplifier, int duration, boolean ambient, boolean visible, boolean icon) {
 public int getEntityId() { return entity; }
 public Holder<String> getEffect() { return effect; }
 public int getEffectAmplifier() { return amplifier; }
 public int getEffectDurationTicks() { return duration; }
 public boolean isEffectAmbient() { return ambient; }
 public boolean isEffectVisible() { return visible; }
 public boolean effectShowsIcon() { return icon; }
}
""",
    "net/minecraft/network/protocol/game/ClientboundRemoveMobEffectPacket.java": """
package net.minecraft.network.protocol.game;
import net.minecraft.core.Holder;
public record ClientboundRemoveMobEffectPacket(int entityId, Holder<String> effect) {}
""",
    "com/mineagent/mcevent/Events.java": """
package com.mineagent.mcevent;
import java.util.*;
public class Events {
 static final List<Map<String,Object>> captured = new ArrayList<>();
 public static void report(String type, Map<String,Object> data) {
  Map<String,Object> event = new LinkedHashMap<>();
  event.put("type", type); event.put("data", data); captured.add(event);
 }
}
""",
}

VERIFY = r'''
package com.mineagent.mcevent;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.protocol.game.*;
public class VerifyEventTrackers {
 static void check(boolean b, String label) {
  if (!b) throw new AssertionError(label);
 }
 @SuppressWarnings("unchecked")
 static Map<String,Object> data(int index) {
  return (Map<String,Object>) Events.captured.get(index).get("data");
 }
 static ClientboundUpdateMobEffectPacket update(int id, Holder<String> e, int a, int d) {
  return new ClientboundUpdateMobEffectPacket(id,e,a,d,false,true,true);
 }
 public static void main(String[] args) {
  Minecraft mc=new Minecraft(); mc.level=new Object(); mc.player=new LivingEntity();
  LivingEntity player=mc.player;
  Holder<String> effect=new Holder<>("minecraft:speed");
  var added=update(7,effect,0,200);
  EffectTracker.onUpdate(added,mc);
  check(Events.captured.size()==1,"effect added count");
  check(Events.captured.get(0).get("type").equals("effect_change"),"effect type");
  check(data(0).get("action").equals("added") && data(0).get("before")==null,"added state");
  check(data(0).get("effect").equals("minecraft:speed"),"effect id");
  check(data(0).get("after").equals(Map.of("amplifier",0,"duration_ticks",200,
   "ambient",false,"visible",true,"show_icon",true)),"after fields");
  MobEffectInstance old=new MobEffectInstance(0,200,false,true,true);
  player.effects.put(effect,old);
  EffectTracker.onUpdate(added,mc);
  check(Events.captured.size()==1,"identical snapshot suppressed");
  EffectTracker.onUpdate(update(7,effect,2,-1),mc);
  check(Events.captured.size()==2 && data(1).get("action").equals("updated"),"updated state");
  Map<?,?> before=(Map<?,?>)data(1).get("before");
  Map<?,?> after=(Map<?,?>)data(1).get("after");
  check(after.get("duration_ticks").equals(-1),"infinite duration retained");
  old.duration=9; old.amplifier=8; old.ambient=true; old.visible=false; old.icon=false;
  check(before.equals(Map.of("amplifier",0,"duration_ticks",200,"ambient",false,
   "visible",true,"show_icon",true)),"before snapshot independent of live effect");
  var remove=new ClientboundRemoveMobEffectPacket(7,effect);
  EffectTracker.onRemove(remove,mc);
  check(data(2).get("action").equals("removed") && data(2).get("before")!=null
   && data(2).get("after")==null,"remove existing");
  player.effects.clear();
  EffectTracker.onRemove(remove,mc);
  check(data(3).get("action").equals("removed") && data(3).get("before")==null
   && data(3).get("after")==null,"remove absent still reported");
  EffectTracker.onUpdate(update(99,effect,0,100),mc);
  EffectTracker.onRemove(new ClientboundRemoveMobEffectPacket(99,effect),mc);
  check(Events.captured.size()==4,"other entity effect ignored");
  mc.level=null;
  EffectTracker.onUpdate(added,mc); EffectTracker.onRemove(remove,mc);
  ItemBreakTracker.onEntityEvent(player,(byte)47,mc);
  check(Events.captured.size()==4,"no world ignored");
  mc.level=new Object(); mc.player=null;
  EffectTracker.onUpdate(added,mc); EffectTracker.onRemove(remove,mc);
  ItemBreakTracker.onEntityEvent(player,(byte)47,mc);
  check(Events.captured.size()==4,"no player ignored");
  mc.player=player;
  byte[] codes={47,48,49,50,51,52,65,68};
  EquipmentSlot[] slots={EquipmentSlot.MAINHAND,EquipmentSlot.OFFHAND,EquipmentSlot.HEAD,
   EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET,EquipmentSlot.BODY,EquipmentSlot.SADDLE};
  for(int i=0;i<codes.length;i++) {
   player.items.put(slots[i],new ItemStack("minecraft:test_"+slots[i].getName()));
   ItemBreakTracker.onEntityEvent(player,codes[i],mc);
   int index=4+i;
   check(Events.captured.get(index).get("type").equals("item_break"),"item break type");
   check(data(index).get("slot").equals(slots[i].getName()),"slot mapping "+codes[i]);
   check(data(index).get("item").equals("minecraft:test_"+slots[i].getName()),"item id "+codes[i]);
   check(new ArrayList<>(data(index).keySet()).equals(List.of("item","slot")),"item field order");
  }
  player.items.clear();
  ItemBreakTracker.onEntityEvent(player,(byte)47,mc);
  check(data(12).containsKey("item") && data(12).get("item")==null,"empty item is null");
  ItemBreakTracker.onEntityEvent(player,(byte)3,mc);
  ItemBreakTracker.onEntityEvent(new LivingEntity(),(byte)47,mc);
  check(Events.captured.size()==13,"ordinary event and other entity ignored");
  List<String> lines=EventCatalog.render().lines().toList();
  check(Collections.frequency(lines,"effect_change effect action before after")==1,"effect catalog");
  check(Collections.frequency(lines,"item_break item slot")==1,"item catalog");
  check(new ArrayList<>(data(0).keySet()).equals(List.of("effect","action","before","after")),
   "effect field order");
  System.out.println(Json.write(Events.captured));
  System.out.println(Json.write(Map.of("message","中文\"引号\n换行\\反斜杠")));
 }
}
'''


def main():
    source = Path(__file__).resolve().parents[1] / "src/main/java/com/mineagent/mcevent"
    with tempfile.TemporaryDirectory(prefix="mcevent-trackers-") as temporary:
        root = Path(temporary)
        files = []
        for name, content in {**STUBS, "com/mineagent/mcevent/VerifyEventTrackers.java": VERIFY}.items():
            path = root / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(content, encoding="utf-8")
            files.append(str(path))
        files.extend(str(source / name) for name in (
            "EffectTracker.java", "ItemBreakTracker.java", "EventCatalog.java", "Json.java"))
        subprocess.run(["javac", "--release", "25", "-encoding", "UTF-8", "-d", str(root / "classes"),
                        *files], check=True)
        output = subprocess.run(["java", "-cp", str(root / "classes"),
                                 "com.mineagent.mcevent.VerifyEventTrackers"],
                                check=True, capture_output=True, text=True, encoding="utf-8")
        events_line, escaped_line = output.stdout.splitlines()
        events = json.loads(events_line)
        assert len(events) == 13
        assert events[1]["data"]["after"]["duration_ticks"] == -1
        assert events[12]["data"] == {"item": None, "slot": "mainhand"}
        assert json.loads(escaped_line) == {"message": '中文"引号\n换行\\反斜杠'}
    print("VerifyEventTrackers OK: effect transitions/snapshots/filters, eight break slots, null item, catalog, JSON")
    print("Scope: isolated Java stubs; packet dispatch, Mixin injection and live Minecraft are not tested.")


if __name__ == "__main__":
    main()
