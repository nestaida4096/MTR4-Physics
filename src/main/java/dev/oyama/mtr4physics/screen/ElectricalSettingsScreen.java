package dev.oyama.mtr4physics.screen;

import dev.oyama.mtr4physics.network.MTR4PhysicsClient;
import dev.oyama.mtr4physics.physics.ElectricalSystemModel;
import org.mtr.mapping.holder.ClickableWidget;
import org.mtr.mapping.holder.MinecraftClient;
import org.mtr.mapping.holder.Screen;
import org.mtr.mapping.holder.Text;
import org.mtr.mapping.mapper.ButtonWidgetExtension;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.ScreenExtension;
import org.mtr.mapping.mapper.TextFieldWidgetExtension;
import org.mtr.mapping.tool.TextCase;
import org.mtr.mod.screen.MTRScreenBase;

/** Minimal substation UI: output voltage and supply type/frequency. */
public final class ElectricalSettingsScreen extends MTRScreenBase {
    private final ScreenExtension previous;
    private final Long sidingId;
    private final String defaultSectionId;
    private TextFieldWidgetExtension voltage, frequency;
    private ButtonWidgetExtension supplyButton;
    private boolean ac;
    private boolean internalSourceEnabled = true;
    private ButtonWidgetExtension sourceButton;
    public ElectricalSettingsScreen(ScreenExtension previous, long sidingId) {
        super(previous); this.previous=previous; this.sidingId=sidingId; this.defaultSectionId="traction-"+sidingId;
    }
    public ElectricalSettingsScreen(ScreenExtension previous, String sectionId) {
        super(previous); this.previous=previous; this.sidingId=null; this.defaultSectionId=sectionId;
        voltage=new TextFieldWidgetExtension(0,0,280,20,32,TextCase.DEFAULT,"[^0-9.]",null);
        frequency=new TextFieldWidgetExtension(0,0,280,20,32,TextCase.DEFAULT,"[^0-9.]",null);
    }
    @Override protected void init2() {
        super.init2();
        int left=Math.max(12,width/2-140), top=Math.max(50,height/2-80);
        voltage=new TextFieldWidgetExtension(left,top+20,280,20,32,TextCase.DEFAULT,"[^0-9.]",null);
        frequency=new TextFieldWidgetExtension(left,top+64,280,20,32,TextCase.DEFAULT,"[^0-9.]",null);
        voltage.setText2("1500");
        frequency.setText2("50");
        addChild(new ClickableWidget(voltage)); addChild(new ClickableWidget(frequency));
        if(sidingId==null) {
            MTR4PhysicsClient.requestSubstations();
            supplyButton=button(left,top+98,130,"Supply: DC",ignored->{ac=!ac;typeText();});
            addChild(new ClickableWidget(supplyButton));
            sourceButton=button(left+150,top+98,130,"Internal: ON",ignored->{internalSourceEnabled=!internalSourceEnabled;sourceText();});
            addChild(new ClickableWidget(sourceButton));
            addChild(new ClickableWidget(button(left,top+132,130,"Load saved",ignored->loadSaved())));
            addChild(new ClickableWidget(button(left+150,top+132,130,"Save",ignored->save())));
        } else {
            supplyButton=button(left,top+98,130,"Supply: DC",ignored->{ac=!ac;typeText();});
            addChild(new ClickableWidget(supplyButton));
            sourceButton=button(left+150,top+98,130,"Internal: ON",ignored->{internalSourceEnabled=!internalSourceEnabled;sourceText();});
            addChild(new ClickableWidget(sourceButton));
            addChild(new ClickableWidget(button(left,top+132,130,"Save",ignored->save())));
        }
        addChild(new ClickableWidget(button(12,height-30,90,"Back",ignored->MinecraftClient.getInstance().openScreen(new Screen(previous)))));
    }
    private ButtonWidgetExtension button(int x,int y,int w,String label,java.util.function.Consumer<Object> action){
        ButtonWidgetExtension b=new ButtonWidgetExtension(x,y,w,20,action::accept);
        b.setMessage2(new Text(org.mtr.mapping.mapper.TextHelper.literal(label).data)); return b;
    }
    private void typeText(){supplyButton.setMessage2(new Text(org.mtr.mapping.mapper.TextHelper.literal(ac?"Supply: AC":"Supply: DC").data));}
    private void sourceText(){if(sourceButton!=null)sourceButton.setMessage2(new Text(org.mtr.mapping.mapper.TextHelper.literal(internalSourceEnabled?"Internal: ON":"Internal: OFF").data));}
    private void loadSaved(){
        var s=MTR4PhysicsClient.substations().get(defaultSectionId); if(s==null)return;
        voltage.setText2(Double.toString(s.nominalVoltageV())); frequency.setText2(Double.toString(s.acFrequencyHz()));
        ac=s.supplyType()==ElectricalSystemModel.SupplyType.AC; internalSourceEnabled=s.internalSourceEnabled(); typeText(); sourceText();
    }
    private void save(){
        try {
            double v=Double.parseDouble(voltage.getText2()), hz=ac?Double.parseDouble(frequency.getText2()):0;
            if(v<=0||(ac&&hz<=0))throw new IllegalArgumentException("Voltage/frequency must be positive");
            if(sidingId==null){
                String[] p=defaultSectionId.split("_"); int x=Integer.parseInt(p[p.length-3]), y=Integer.parseInt(p[p.length-2]), z=Integer.parseInt(p[p.length-1]);
                String dimension=defaultSectionId.substring("substation_".length(),defaultSectionId.lastIndexOf("_"+x+"_"+y+"_"+z)).replace('_',':');
                MTR4PhysicsClient.updateSubstation(new ElectricalSystemModel.Substation(defaultSectionId,
                        ac?ElectricalSystemModel.SupplyType.AC:ElectricalSystemModel.SupplyType.DC,v,hz,0.08,3000,500,1.15,dimension,x,y,z,internalSourceEnabled));
            } else {
                var type=ac?ElectricalSystemModel.SupplyType.AC:ElectricalSystemModel.SupplyType.DC;
                MTR4PhysicsClient.updateElectrical(sidingId,
                        new ElectricalSystemModel.Substation(defaultSectionId, type, v, hz,
                                0.08, 3000, 500, 1.15, "minecraft:overworld", 0, 0, 0,
                                internalSourceEnabled));
            }
            MinecraftClient.getInstance().openScreen(new Screen(previous));
        } catch(RuntimeException e){dev.oyama.mtr4physics.MTR4Physics.LOGGER.warn("Invalid substation settings",e);}
    }
    @Override public void render(GraphicsHolder g,int mouseX,int mouseY,float delta){
        super.render(g,mouseX,mouseY,delta); int left=Math.max(12,width/2-140),top=Math.max(50,height/2-80);
        g.drawText(org.mtr.mapping.mapper.TextHelper.literal("Substation output settings"),left,top-24,0xFFFFFFFF,false,GraphicsHolder.getDefaultLight());
        g.drawText(org.mtr.mapping.mapper.TextHelper.literal("Output voltage (V)"),left,top,0xFFFFFFFF,false,GraphicsHolder.getDefaultLight());
        g.drawText(org.mtr.mapping.mapper.TextHelper.literal("Frequency (Hz; AC only)"),left,top+44,0xFFFFFFFF,false,GraphicsHolder.getDefaultLight());
        g.drawText(org.mtr.mapping.mapper.TextHelper.literal("Internal source: "+(internalSourceEnabled?"enabled":"disabled")),left,top+120,0xFFFFFFFF,false,GraphicsHolder.getDefaultLight());
        g.drawText(org.mtr.mapping.mapper.TextHelper.literal("Current limit controls maximum output power"),left,top+154,0xFFCCCCCC,false,GraphicsHolder.getDefaultLight());
        if (sidingId != null) {
            g.drawText(org.mtr.mapping.mapper.TextHelper.literal(
                    "Set each train's rated voltage separately in Vehicle Compatibility."),
                    left, top + 170, 0xFFFFCC80, false, GraphicsHolder.getDefaultLight());
        }
    }
}
