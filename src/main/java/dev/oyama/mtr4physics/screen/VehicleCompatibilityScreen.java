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

/** Minimal vehicle-side compatibility: rated voltage, AC/DC and frequency. */
public final class VehicleCompatibilityScreen extends MTRScreenBase {
    private final ScreenExtension previous;
    private TextFieldWidgetExtension idField, voltageField, frequencyField;
    private ButtonWidgetExtension typeButton;
    private boolean ac;
    public VehicleCompatibilityScreen(ScreenExtension previous) { super(previous); this.previous=previous; }

    @Override protected void init2() {
        super.init2();
        MTR4PhysicsClient.requestVehicleProfiles();
        int left=Math.max(12,width/2-150), top=Math.max(45,height/2-100);
        idField=field(left,top+18,"");
        voltageField=field(left,top+62,"1500");
        frequencyField=field(left,top+106,"50");
        addChild(new ClickableWidget(idField));
        addChild(new ClickableWidget(voltageField));
        addChild(new ClickableWidget(frequencyField));
        typeButton=button(left,top+142,140,"Supply: DC",ignored->{ac=!ac;typeText();});
        addChild(new ClickableWidget(typeButton));
        addChild(new ClickableWidget(button(left+155,top+142,145,"Detected ID",ignored->{
            var ids=MTR4PhysicsClient.detectedVehicleIds();
            if(!ids.isEmpty()) idField.setText2(ids.get(0));
        })));
        addChild(new ClickableWidget(button(left,top+174,140,"Load saved",ignored->load())));
        addChild(new ClickableWidget(button(left+155,top+174,145,"Save",ignored->save())));
        addChild(new ClickableWidget(button(12,height-30,90,"Back",ignored->
                MinecraftClient.getInstance().openScreen(new Screen(previous)))));
    }
    private TextFieldWidgetExtension field(int x,int y,String value) {
        TextFieldWidgetExtension f=new TextFieldWidgetExtension(x,y,300,20,128,TextCase.DEFAULT,null,null);
        f.setText2(value); return f;
    }
    private ButtonWidgetExtension button(int x,int y,int w,String label,java.util.function.Consumer<Object> action) {
        ButtonWidgetExtension b=new ButtonWidgetExtension(x,y,w,20,action::accept);
        b.setMessage2(new Text(org.mtr.mapping.mapper.TextHelper.literal(label).data)); return b;
    }
    private void typeText() {
        typeButton.setMessage2(new Text(org.mtr.mapping.mapper.TextHelper.literal(ac?"Supply: AC":"Supply: DC").data));
    }
    private void load() {
        var p=MTR4PhysicsClient.vehicleProfiles().get(idField.getText2().trim());
        if(p==null)return;
        voltageField.setText2(Double.toString((p.minimumVoltageV()+p.maximumVoltageV())/2));
        frequencyField.setText2(Double.toString((p.minimumAcFrequencyHz()+p.maximumAcFrequencyHz())/2));
        ac=p.supplyType()==ElectricalSystemModel.SupplyType.AC; typeText();
    }
    private void save() {
        try {
            String id=idField.getText2().trim();
            double v=Double.parseDouble(voltageField.getText2());
            double hz=ac?Double.parseDouble(frequencyField.getText2()):0;
            if(id.isBlank()||v<=0||(ac&&hz<=0)) throw new IllegalArgumentException("Invalid vehicle supply profile");
            MTR4PhysicsClient.updateVehicleCompatibility(id,new ElectricalSystemModel.VehicleCompatibility(
                    ac?ElectricalSystemModel.SupplyType.AC:ElectricalSystemModel.SupplyType.DC,
                    v*.75,v*1.25,ac?hz*.9:0,ac?hz*1.1:0,v*.8,v*.85,v*1.08));
        } catch(RuntimeException e) {
            dev.oyama.mtr4physics.MTR4Physics.LOGGER.warn("Invalid vehicle supply compatibility",e);
        }
    }
    @Override public void render(GraphicsHolder g,int mouseX,int mouseY,float delta) {
        super.render(g,mouseX,mouseY,delta);
        int left=Math.max(12,width/2-150),top=Math.max(45,height/2-100);
        g.drawText(org.mtr.mapping.mapper.TextHelper.literal("Vehicle electrical compatibility"),left,top-24,0xFFFFFFFF,false,GraphicsHolder.getDefaultLight());
        g.drawText(org.mtr.mapping.mapper.TextHelper.literal("Stable MTR vehicle ID"),left,top,0xFFFFFFFF,false,GraphicsHolder.getDefaultLight());
        g.drawText(org.mtr.mapping.mapper.TextHelper.literal("Rated voltage (V)"),left,top+44,0xFFFFFFFF,false,GraphicsHolder.getDefaultLight());
        g.drawText(org.mtr.mapping.mapper.TextHelper.literal("Frequency (Hz; AC only)"),left,top+88,0xFFFFFFFF,false,GraphicsHolder.getDefaultLight());
    }
}
