package fr.diamondclaim;

import java.util.*;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

@Mod("diamondclaim")
public class DiamondClaim {
    public DiamondClaim() {
        MinecraftForge.EVENT_BUS.register(this);
        net.minecraftforge.fml.ModLoadingContext.get().registerExtensionPoint(
            net.minecraftforge.fml.IExtensionPoint.DisplayTest.class,
            () -> new net.minecraftforge.fml.IExtensionPoint.DisplayTest(() -> net.minecraftforge.network.NetworkConstants.IGNORESERVERONLY, (remote, server) -> true));
    }
    static class Selection { String dimension; ChunkPos first, second; }
    final Map<UUID, Selection> selections = new HashMap<>();
    int toggleSelection(ServerPlayer p) {
        if(selections.remove(p.getUUID()) != null) return msg(p,"Mode sélection désactivé.",1);
        selections.put(p.getUUID(),new Selection());
        return msg(p,"Mode sélection activé : hache en bois, clic gauche puis clic droit sur les deux coins.",1);
    }
    boolean select(ServerPlayer p, BlockPos pos, boolean first) {
        Selection s=selections.get(p.getUUID());
        if(s==null || !p.getMainHandItem().is(Items.WOODEN_AXE)) return false;
        String dim=p.serverLevel().dimension().location().toString();
        if(!dim.equals(s.dimension)) {s.first=null;s.second=null;s.dimension=dim;}
        ChunkPos cp=new ChunkPos(pos);
        if(first) s.first=cp; else s.second=cp;
        msg(p,"Coin "+(first?1:2)+" : chunk "+cp.x+", "+cp.z,1);
        if(s.first!=null && s.second!=null) selectionInfo(p);
        return true;
    }
    int selectionInfo(ServerPlayer p) {
        Selection s=selections.get(p.getUUID());
        if(s==null || s.first==null || s.second==null || !p.serverLevel().dimension().location().toString().equals(s.dimension)) return msg(p,"Sélectionnez deux coins dans cette dimension.",0);
        long w=Math.abs((long)s.first.x-s.second.x)+1, d=Math.abs((long)s.first.z-s.second.z)+1;
        if(w>16 || d>16) return msg(p,"Sélection trop grande : maximum 16 × 16 chunks.",0);
        return msg(p,"Sélection : "+w+" × "+d+" chunks, prix : "+(w*d*10)+" diamants. /claim create <nom>",1);
    }
    int buySelection(ServerPlayer p,String name,boolean admin) {
        if(selectionInfo(p)==0) return 0;
        Selection s=selections.get(p.getUUID());
        int result=buyRectangle(p,name,Math.abs(s.first.x-s.second.x)+1,Math.abs(s.first.z-s.second.z)+1,admin,new ChunkPos(Math.min(s.first.x,s.second.x),Math.min(s.first.z,s.second.z)));
        if(result==1) selections.remove(p.getUUID());
        return result;
    }
    @SubscribeEvent public void selectLeft(PlayerInteractEvent.LeftClickBlock e) {
        if(e.getEntity() instanceof ServerPlayer p && selections.containsKey(p.getUUID()) && p.getMainHandItem().is(Items.WOODEN_AXE)) {
            e.setCanceled(true);
            if(e.getAction()==PlayerInteractEvent.LeftClickBlock.Action.START) select(p,e.getPos(),true);
        }
    }
    @SubscribeEvent public void logout(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e) { selections.remove(e.getEntity().getUUID()); }
    static int rename(ServerPlayer p,Claim c,String name) {
        if(!manages(p,c)) return msg(p,"Accès refusé.",0);
        Data d=data(p.serverLevel());
        if(d.claims.values().stream().anyMatch(a->a.owner().equals(c.owner()) && a.zone().equalsIgnoreCase(name) && !sameZone(a,c))) return msg(p,"Ce nom existe déjà.",0);
        d.claims.replaceAll((k,a)->sameZone(c,a)?new Claim(a.owner(),a.name(),a.trusted(),a.pvp(),name):a);
        d.setDirty();return msg(p,"Zone renommée : "+name,1);
    }
    record Claim(UUID owner, String name, Set<UUID> trusted, boolean pvp, String zone) {}
    static final UUID ADMIN = new UUID(0,0);
    static class Data extends SavedData {
        final Map<String, Claim> claims = new HashMap<>();
        static Data load(CompoundTag tag) {
            Data d = new Data();
            ListTag list = tag.getList("claims", Tag.TAG_COMPOUND);
            for (int i=0;i<list.size();i++) {
                CompoundTag c = list.getCompound(i);
                Set<UUID> trusted = new HashSet<>();
                ListTag t = c.getList("trusted", Tag.TAG_STRING);
                for(int j=0;j<t.size();j++) trusted.add(UUID.fromString(t.getString(j)));
                d.claims.put(c.getString("key"),new Claim(c.getUUID("owner"),c.getString("name"),trusted,c.getBoolean("pvp"),c.contains("zone")?c.getString("zone"):"ancien-"+UUID.nameUUIDFromBytes(c.getString("key").getBytes(java.nio.charset.StandardCharsets.UTF_8))));
            }
            return d;
        }
        @Override public CompoundTag save(CompoundTag tag) {
            ListTag list = new ListTag();
            claims.forEach((key,c)-> {
                CompoundTag n = new CompoundTag(); n.putString("key",key); n.putUUID("owner",c.owner()); n.putString("name",c.name());
                ListTag t = new ListTag(); c.trusted().forEach(u->t.add(StringTag.valueOf(u.toString()))); n.putBoolean("pvp",c.pvp()); n.putString("zone",c.zone()); n.put("trusted",t); list.add(n);
            });
            tag.put("claims",list); return tag;
        }
    }
    static Data data(ServerLevel l) { return l.getServer().overworld().getDataStorage().computeIfAbsent(Data::load,Data::new,"diamondclaim"); }
    static String key(ServerLevel l, BlockPos p) { ChunkPos c = new ChunkPos(p); return l.dimension().location()+" / "+c.x+" / "+c.z; }
    static Claim claim(ServerPlayer p) { return data(p.serverLevel()).claims.get(key(p.serverLevel(),p.blockPosition())); }
    static int msg(ServerPlayer p,String s,int result) { p.sendSystemMessage(Component.literal(s)); return result; }
    static boolean allowed(ServerPlayer p, BlockPos pos) {
        Claim c = data(p.serverLevel()).claims.get(key(p.serverLevel(),pos));
        return p.hasPermissions(2) || c==null || c.owner().equals(p.getUUID()) || c.trusted().contains(p.getUUID());
    }
    static int buy(ServerPlayer p) { return buyZone(p,"zone-"+UUID.randomUUID().toString().substring(0,8),1,1,false); }
    static int buyZone(ServerPlayer p,String zone,int width,int depth,boolean admin) {
        return buyRectangle(p,zone,width,depth,admin,new ChunkPos(p.blockPosition()));
    }
    static int buyRectangle(ServerPlayer p,String zone,int width,int depth,boolean admin,ChunkPos start) {
        if(admin && !p.hasPermissions(2)) return 0;
        Data d=data(p.serverLevel()); UUID owner=admin?ADMIN:p.getUUID();
        if(d.claims.values().stream().anyMatch(c->c.owner().equals(owner)&&c.zone().equalsIgnoreCase(zone))) return msg(p,"Ce nom de zone existe déjà.",0);
        List<String> keys=new ArrayList<>();
        for(int x=0;x<width;x++) for(int z=0;z<depth;z++) {
            String k=p.serverLevel().dimension().location()+" / "+(start.x+x)+" / "+(start.z+z);
            if(d.claims.containsKey(k)) return msg(p,"Un chunk est déjà réservé. Aucun diamant prélevé.",0);
            keys.add(k);
        }
        int price=admin?0:keys.size()*10; var inv=p.getInventory(); int count=0;
        for(var stack:inv.items) if(stack.is(Items.DIAMOND)) count+=stack.getCount();
        if(count<price) return msg(p,"Il faut "+price+" diamants.",0);
        int left=price; for(var stack:inv.items) if(stack.is(Items.DIAMOND)&&left>0) {int n=Math.min(left,stack.getCount());stack.shrink(n);left-=n;}
        inv.setChanged();
        for(String k:keys) d.claims.put(k,new Claim(owner,admin?"Administration":p.getGameProfile().getName(),new HashSet<>(),false,zone));
        d.setDirty(); return msg(p,"Zone "+zone+" : "+keys.size()+" chunks achetés pour "+price+" diamants.",1);
    }
    static boolean manages(ServerPlayer p,Claim c) {return c!=null&&(c.owner().equals(p.getUUID())||p.hasPermissions(2));}
    static boolean sameZone(Claim a,Claim b) {return a.owner().equals(b.owner())&&a.zone().equals(b.zone());}
    static Claim named(ServerPlayer p,String name) {return data(p.serverLevel()).claims.values().stream().filter(c->c.owner().equals(p.getUUID())&&c.zone().equalsIgnoreCase(name)).findFirst().orElse(null);}
    static int remove(ServerPlayer p) {return removeZone(p,claim(p));}
    static int removeZone(ServerPlayer p,Claim c) {
        if(!manages(p,c)) return msg(p,"Accès refusé.",0);
        Data d=data(p.serverLevel()); d.claims.entrySet().removeIf(e->sameZone(c,e.getValue()));d.setDirty();return msg(p,"Zone libérée, sans remboursement.",1);
    }
    static int trust(ServerPlayer p,ServerPlayer other,boolean add) {return trustZone(p,claim(p),other,add);}
    static int trustZone(ServerPlayer p,Claim c,ServerPlayer other,boolean add) {
        if(!manages(p,c)) return msg(p,"Accès refusé.",0);
        Data d=data(p.serverLevel()); for(Claim a:d.claims.values()) if(sameZone(c,a)) {if(add)a.trusted().add(other.getUUID());else a.trusted().remove(other.getUUID());}
        d.setDirty();return msg(p,"Membres de la zone "+c.zone()+" mis à jour.",1);
    }
    static int pvp(ServerPlayer p,boolean enabled) {return pvpZone(p,claim(p),enabled);}
    static int pvpZone(ServerPlayer p,Claim c,boolean enabled) {
        if(!manages(p,c)) return msg(p,"Accès refusé.",0);
        Data d=data(p.serverLevel());d.claims.replaceAll((k,a)->sameZone(c,a)?new Claim(a.owner(),a.name(),a.trusted(),enabled,a.zone()):a);d.setDirty();return msg(p,"PvP zone "+c.zone()+" : "+(enabled?"ON":"OFF"),1);
    }
    static int pvpAll(ServerPlayer p,boolean enabled) {
        Data d=data(p.serverLevel());d.claims.replaceAll((k,a)->a.owner().equals(p.getUUID())?new Claim(a.owner(),a.name(),a.trusted(),enabled,a.zone()):a);d.setDirty();return msg(p,"PvP de tous vos claims : "+(enabled?"ON":"OFF"),1);
    }
    static Claim at(ServerLevel l, BlockPos p) { return data(l).claims.get(key(l,p)); }
    static boolean protectedAt(ServerLevel l, BlockPos p) { return at(l,p)!=null; }
    static boolean authorized(Claim c, UUID u) { return c==null || (u!=null && (c.owner().equals(u)||c.trusted().contains(u))); }
    static UUID actor(net.minecraft.world.entity.Entity e) {
        if(e instanceof net.minecraft.world.entity.player.Player p) return p.getUUID();
        if(e instanceof net.minecraft.world.entity.projectile.Projectile p && p.getOwner()!=null && p.getOwner()!=e) return actor(p.getOwner());
        return null;
    }
    static boolean noPvp(ServerLevel l, BlockPos pos) { Claim c=at(l,pos); return c!=null && !c.pvp(); }
    static UUID sourceActor(net.minecraft.world.damagesource.DamageSource source) {
        UUID u=actor(source.getEntity()); return u!=null?u:actor(source.getDirectEntity());
    }
    static boolean denyDamage(net.minecraft.world.entity.LivingEntity target, net.minecraft.world.damagesource.DamageSource source) {
        if(!(target.level() instanceof ServerLevel l)) return false;
        Claim c=at(l,target.blockPosition()); UUID u=sourceActor(source);
        if(target instanceof ServerPlayer p) {
            if(u==null || u.equals(p.getUUID())) return false;
            ServerPlayer attacker=l.getServer().getPlayerList().getPlayer(u);
            return noPvp(l,p.blockPosition()) || (attacker!=null && noPvp(attacker.serverLevel(),attacker.blockPosition()));
        }
        return c!=null && target instanceof net.minecraft.world.entity.animal.Animal && u!=null && !authorized(c,u) && !(l.getServer().getPlayerList().getPlayer(u) instanceof ServerPlayer && l.getServer().getPlayerList().getPlayer(u).hasPermissions(2));
    }
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.HIGHEST) public void damage(net.minecraftforge.event.entity.living.LivingAttackEvent e) {
        if(denyDamage(e.getEntity(),e.getSource())) e.setCanceled(true);
    }
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.HIGHEST) public void hurt(net.minecraftforge.event.entity.living.LivingHurtEvent e) {
        if(denyDamage(e.getEntity(),e.getSource())) e.setCanceled(true);
    }
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.HIGHEST) public void finalDamage(net.minecraftforge.event.entity.living.LivingDamageEvent e) {
        if(denyDamage(e.getEntity(),e.getSource())) e.setCanceled(true);
    }
    @SubscribeEvent public void attack(net.minecraftforge.event.entity.player.AttackEntityEvent e) {
        if(!(e.getEntity() instanceof ServerPlayer p)) return;
        Claim c=at(p.serverLevel(),e.getTarget().blockPosition());
        if(e.getTarget() instanceof ServerPlayer) { if(noPvp(p.serverLevel(),p.blockPosition()) || (c!=null && !c.pvp())) e.setCanceled(true); }
        else if(c!=null && (!(e.getTarget() instanceof net.minecraft.world.entity.LivingEntity) || e.getTarget() instanceof net.minecraft.world.entity.animal.Animal) && !allowed(p,e.getTarget().blockPosition())) e.setCanceled(true);
    }
    static int trustAll(ServerPlayer p, ServerPlayer other, boolean add) {
        Data d=data(p.serverLevel()); int n=0;
        for(Claim c:d.claims.values()) if(c.owner().equals(p.getUUID())) { if(add)c.trusted().add(other.getUUID()); else c.trusted().remove(other.getUUID()); n++; }
        d.setDirty(); return msg(p,"Claims mis à jour : "+n,1);
    }
    static int adminClaim(ServerPlayer p) {
        if(!p.hasPermissions(2)) return 0;
        if(claim(p)!=null) return msg(p,"Chunk déjà réservé.",0);
        Data d=data(p.serverLevel()); d.claims.put(key(p.serverLevel(),p.blockPosition()),new Claim(ADMIN,"Administration",new HashSet<>(),false,"admin-"+UUID.randomUUID())); d.setDirty(); return msg(p,"Claim administratif créé gratuitement.",1);
    }
    @SubscribeEvent public void entityUse(PlayerInteractEvent.EntityInteract e) {
        if(e.getEntity() instanceof ServerPlayer p && !allowed(p,e.getTarget().blockPosition()) && !(e.getTarget() instanceof ServerPlayer)) e.setCanceled(true);
    }
    @SubscribeEvent public void fluid(BlockEvent.FluidPlaceBlockEvent e) {
        if(e.getLevel() instanceof ServerLevel l && protectedAt(l,e.getPos())) e.setCanceled(true);
    }
    @SubscribeEvent public void piston(net.minecraftforge.event.level.PistonEvent.Pre e) {
        if(!(e.getLevel() instanceof ServerLevel l)) return;
        // Conservative: prevent piston movement near a claimed boundary.
        for(int i=-13;i<=13;i++) if(protectedAt(l,e.getPos().relative(e.getDirection(),i))) { e.setCanceled(true); return; }
    }
    @SubscribeEvent public void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("claim").executes(c->buy(c.getSource().getPlayerOrException()))
            .then(Commands.literal("select").executes(c->toggleSelection(c.getSource().getPlayerOrException())))
            .then(Commands.literal("selection").executes(c->selectionInfo(c.getSource().getPlayerOrException())))
            .then(Commands.literal("rename").then(Commands.argument("nom",StringArgumentType.word()).executes(c->{var p=c.getSource().getPlayerOrException();return rename(p,claim(p),StringArgumentType.getString(c,"nom"));})))
            .then(Commands.literal("create").then(Commands.argument("nom",StringArgumentType.word()).executes(c->buySelection(c.getSource().getPlayerOrException(),StringArgumentType.getString(c,"nom"),false)).then(Commands.argument("largeur",IntegerArgumentType.integer(1,16)).then(Commands.argument("profondeur",IntegerArgumentType.integer(1,16)).executes(c->buyZone(c.getSource().getPlayerOrException(),StringArgumentType.getString(c,"nom"),IntegerArgumentType.getInteger(c,"largeur"),IntegerArgumentType.getInteger(c,"profondeur"),false))))))
            .then(Commands.literal("pvpall").then(Commands.literal("on").executes(c->pvpAll(c.getSource().getPlayerOrException(),true))).then(Commands.literal("off").executes(c->pvpAll(c.getSource().getPlayerOrException(),false))))
            .then(Commands.literal("zone").then(Commands.argument("nom",StringArgumentType.word())
                .then(Commands.literal("pvp").then(Commands.literal("on").executes(c->{var p=c.getSource().getPlayerOrException();return pvpZone(p,named(p,StringArgumentType.getString(c,"nom")),true);})).then(Commands.literal("off").executes(c->{var p=c.getSource().getPlayerOrException();return pvpZone(p,named(p,StringArgumentType.getString(c,"nom")),false);})))
                .then(Commands.literal("trust").then(Commands.argument("joueur",EntityArgument.player()).executes(c->{var p=c.getSource().getPlayerOrException();return trustZone(p,named(p,StringArgumentType.getString(c,"nom")),EntityArgument.getPlayer(c,"joueur"),true);})))
                .then(Commands.literal("untrust").then(Commands.argument("joueur",EntityArgument.player()).executes(c->{var p=c.getSource().getPlayerOrException();return trustZone(p,named(p,StringArgumentType.getString(c,"nom")),EntityArgument.getPlayer(c,"joueur"),false);})))
                .then(Commands.literal("unclaim").executes(c->{var p=c.getSource().getPlayerOrException();return removeZone(p,named(p,StringArgumentType.getString(c,"nom")));}))))
            .then(Commands.literal("admin").requires(c->c.hasPermission(2)).then(Commands.literal("create").then(Commands.argument("nom",StringArgumentType.word()).executes(c->buySelection(c.getSource().getPlayerOrException(),StringArgumentType.getString(c,"nom"),true)))).executes(c->adminClaim(c.getSource().getPlayerOrException())).then(Commands.literal("unclaim").executes(c->remove(c.getSource().getPlayerOrException()))))
            .then(Commands.literal("trustall").then(Commands.argument("joueur",EntityArgument.player()).executes(c->trustAll(c.getSource().getPlayerOrException(),EntityArgument.getPlayer(c,"joueur"),true))))
            .then(Commands.literal("untrustall").then(Commands.argument("joueur",EntityArgument.player()).executes(c->trustAll(c.getSource().getPlayerOrException(),EntityArgument.getPlayer(c,"joueur"),false))))
            .then(Commands.literal("info").executes(c->{var p=c.getSource().getPlayerOrException(); var a=claim(p); return msg(p,a==null?"Chunk libre.":"Zone : "+a.zone()+" | Propriétaire : "+a.name()+" | PvP : "+(a.pvp()?"ON":"OFF"),1);}))
            .then(Commands.literal("pvp").then(Commands.literal("on").executes(c->pvp(c.getSource().getPlayerOrException(),true))).then(Commands.literal("off").executes(c->pvp(c.getSource().getPlayerOrException(),false))))
            .then(Commands.literal("list").executes(c->{var p=c.getSource().getPlayerOrException(); int n=0; for(var a:data(p.serverLevel()).claims.entrySet()) if(a.getValue().owner().equals(p.getUUID())) {msg(p,a.getValue().zone()+" : "+a.getKey(),1);n++;} return msg(p,"Total : "+n,1);}))
            .then(Commands.literal("trust").then(Commands.argument("joueur",EntityArgument.player()).executes(c->trust(c.getSource().getPlayerOrException(),EntityArgument.getPlayer(c,"joueur"),true))))
            .then(Commands.literal("untrust").then(Commands.argument("joueur",EntityArgument.player()).executes(c->trust(c.getSource().getPlayerOrException(),EntityArgument.getPlayer(c,"joueur"),false)))));
        e.getDispatcher().register(Commands.literal("unclaim").executes(c->remove(c.getSource().getPlayerOrException())));
    }
    @SubscribeEvent public void breaking(BlockEvent.BreakEvent e) { if(e.getPlayer() instanceof ServerPlayer p && !allowed(p,e.getPos())) {e.setCanceled(true);msg(p,"Chunk protégé.",0);} }
    @SubscribeEvent public void placing(BlockEvent.EntityPlaceEvent e) { if(e.getLevel() instanceof ServerLevel l && !(e.getEntity() instanceof ServerPlayer p && p.hasPermissions(2)) && !authorized(at(l,e.getPos()),actor(e.getEntity()))) e.setCanceled(true); }
    @SubscribeEvent public void multi(BlockEvent.EntityMultiPlaceEvent e) { if(e.getEntity() instanceof ServerPlayer p && e.getReplacedBlockSnapshots().stream().anyMatch(s->!allowed(p,s.getPos()))) e.setCanceled(true); }
    @SubscribeEvent public void interact(PlayerInteractEvent.RightClickBlock e) { if(e.getEntity() instanceof ServerPlayer p) { if(e.getHand()==net.minecraft.world.InteractionHand.MAIN_HAND && select(p,e.getPos(),false)) {e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);e.setCanceled(true);return;} if(!allowed(p,e.getPos())) {e.setCanceled(true);msg(p,"Chunk protégé.",0);} } }
    @SubscribeEvent public void explosion(ExplosionEvent.Detonate e) { if(e.getLevel() instanceof ServerLevel l) e.getAffectedBlocks().removeIf(p->data(l).claims.containsKey(key(l,p))); }
}
