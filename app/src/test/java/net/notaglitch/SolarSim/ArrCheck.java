package net.notaglitch.SolarSim;
import org.junit.Test; import java.lang.reflect.*;
public class ArrCheck { @Test public void run() throws Exception {
  for (Class<?> c : new Class<?>[]{Civ.class, CivView.class, SimView.class, Body.class, Galaxy.class}) for (Field f : c.getDeclaredFields()) {
    if (!Modifier.isStatic(f.getModifiers()) || !f.getType().isArray()) continue; f.setAccessible(true); Object o=f.get(null); if (o==null) continue;
    System.out.println("ARR "+c.getSimpleName()+"."+f.getName()+" "+Array.getLength(o)); } } }
