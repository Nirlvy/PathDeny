package io.github.nirlvy.pathdeny;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.*;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;

public final class Home extends Activity {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final ExecutorService listing=Executors.newSingleThreadExecutor();
    private Client client;
    private Client.Status state;
    private Policy policy;
    private boolean white,night;
    private Runnable afterPermission;
    private int revision,fg,muted,accent,line,amber;
    private LinearLayout root,content;
    private ScrollView scroller;
    private TextView status,sub,tabDeny,tabSafe,summary;
    private Switch master;
    private View lightDot;
    private boolean picking,choosingPresets;
    private boolean inSubpage(){return picking||choosingPresets;}
    private final Map<String,Place> places=new HashMap<>();
    private boolean switching,loaded;
    private int homeScroll;
    private Selection selection;
    private String currentFolder="/";
    private long request;
    private TextView picked,crumb,up;
    private EditText search;
    private ListView browser;
    private final List<Node> files=new ArrayList<>(),visible=new ArrayList<>();
    private BaseAdapter adapter;
    private static final int WRAP=-2,FILL=-1;

    int dp(float x){return (int)(x*getResources().getDisplayMetrics().density+0.5f);}
    int color(String light,String dark){return Color.parseColor(night?dark:light);}
    LinearLayout box(int mode){LinearLayout v=new LinearLayout(this);v.setOrientation(mode);if(mode==0)v.setGravity(Gravity.CENTER_VERTICAL);return v;}
    LinearLayout col(){return box(1);}
    LinearLayout row(){return box(0);}
    void pad(View v,int x,int y){v.setPadding(dp(x),dp(y),dp(x),dp(y));}
    void gap(LinearLayout v,int n){v.addView(new Space(this),new LinearLayout.LayoutParams(v.getOrientation()==0?dp(n):1,v.getOrientation()==0?1:dp(n)));}
    void wide(LinearLayout r,View v){r.addView(v,new LinearLayout.LayoutParams(0,WRAP,1));}
    void tall(LinearLayout r,View v){r.addView(v,new LinearLayout.LayoutParams(FILL,0,1));}
    Glass.Panel glass(int style,int radius){return new Glass.Panel(night,getResources().getDisplayMetrics().density,style,radius);}
    void lift(View v,float z){
        v.setElevation(dp(z));v.setOutlineAmbientShadowColor(night?0xff020411:0xff7288ad);
        v.setOutlineSpotShadowColor(night?0xff030714:0xff647da8);
    }
    void surface(View v,int style,int radius){
        v.setBackground(glass(style,radius));lift(v,style==Glass.HERO?4:1.7f);
    }
    void click(View v,int style,int rad,Runnable handler){
        Drawable fill=style==0?null:glass(style,rad);
        GradientDrawable mask=new GradientDrawable();mask.setColor(-1);mask.setCornerRadius(dp(rad));
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(style==Glass.BLUE?0x60ffffff:night?0x429bcaff:0x3071acff),fill,mask));
        v.setOnClickListener(x->handler.run());v.setFocusable(true);
        lift(v,style==0?0:style==Glass.BLUE?4:style==Glass.SELECTED?2:1.5f);
        if(style!=0)v.setOnTouchListener((view,event)->{
            int a=event.getActionMasked();
            if(a==MotionEvent.ACTION_DOWN)view.animate().scaleX(.975f).scaleY(.965f).setDuration(85).start();
            if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL)
                view.animate().scaleX(1f).scaleY(1f).setDuration(190).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
            return false;
        });
    }
    Drawable glyph(int id,int size,int color){
        Drawable d=getDrawable(id).mutate();if(color!=0)d.setTint(color);
        d.setBounds(0,0,dp(size),dp(size));return d;
    }
    void prefix(TextView v,int id,int size,int color){
        Drawable icon=glyph(id,size,color);
        if(!(v instanceof EditText)){
            // Center the icon and its label as a single group, even on a full-width button.
            icon=new DrawableWrapper(icon){
                @Override public void draw(Canvas canvas){
                    Layout l=v.getLayout();float room=0;
                    if(l!=null){
                        room=l.getWidth();
                        for(int n=0;n<l.getLineCount();n++)room=Math.min(room,l.getWidth()-l.getLineWidth(n));
                    }
                    int save=canvas.save();
                    canvas.translate(Math.max(0,room)*.5f*(v.getLayoutDirection()==View.LAYOUT_DIRECTION_RTL?-1:1),0);
                    super.draw(canvas);canvas.restoreToCount(save);
                }
            };
            icon.setBounds(0,0,dp(size),dp(size));
        }
        v.setCompoundDrawablesRelative(icon,null,null,null);v.setCompoundDrawablePadding(dp(6));
    }
    ImageView art(int id){
        ImageView icon=new ImageView(this);icon.setImageResource(id);icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);return icon;
    }
    void rowIcon(LinearLayout row,int id,int size){
        row.addView(art(id),dp(size),dp(size));gap(row,11);
    }
    TextView text(String t,int size,int color,boolean bold){
        TextView v=new TextView(this);v.setText(t);v.setTextColor(color);v.setTextSize(size);
        v.setIncludeFontPadding(false);v.setLineSpacing(dp(2),1);
        v.setTypeface(Typeface.create(Typeface.DEFAULT,bold?size>=22?650:560:400,false));
        return v;
    }
    TextView button(String label,int style,Runnable handler){
        TextView v=text(label,14,style==1?Color.WHITE:style==2?accent:fg,true);
        v.setGravity(Gravity.CENTER);v.setMinHeight(dp(46));pad(v,12,10);
        click(v,style==1?Glass.BLUE:style==2?Glass.BLUE_MIST:Glass.BUTTON,30,handler);return v;
    }
    void inputStyle(EditText e){
        e.setTextColor(fg);e.setHintTextColor(muted);e.setBackground(glass(Glass.FIELD,24));
        e.setTextSize(15);e.setMinHeight(dp(48));pad(e,16,10);
    }
    TextView caption(String t){TextView v=text(t,13,muted,false);v.setLineSpacing(dp(3),1);return v;}
    void divider(LinearLayout v){View d=new View(this);d.setBackgroundColor(line);v.addView(d,FILL,Math.max(1,dp(0.6f)));}
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    boolean closed(){return isFinishing()||isDestroyed();}
    @Override protected void onCreate(Bundle b){
        super.onCreate(b);
        night=(getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        setTheme(R.style.AppStyle);
        fg=color("#121E36","#F4F7FF");
        muted=color("#465873","#BDCCE4");accent=color("#095FDC","#8BCDFF");line=color("#1F4C6799","#29C1D6F4");
        amber=color("#A04B00","#FFC98D");
        Window w=getWindow();w.setDecorFitsSystemWindows(false);w.setNavigationBarContrastEnforced(false);
        int light=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        client=new Client(this);
        try{policy=Source.current(this);}catch(Exception e){policy=Policy.EMPTY;toast("本地规则格式不正确，请检查");}
        white=Source.prefs(this).getBoolean("white",false);
        root=col();root.setBackground(new Glass.Sky(night));
        root.setOnApplyWindowInsetsListener((v,in)->{
            Insets i=in.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
            int margin=Math.max(dp(16),(v.getRootView().getWidth()-dp(610))/2);
            v.setPadding(margin+i.left,i.top+dp(8),margin+i.right,i.bottom+dp(10));return in;
        });
        setContentView(root);
        if(w.getInsetsController()!=null)w.getInsetsController().setSystemBarsAppearance(night?0:light,light);
        home();
    }
    @Override protected void onResume(){
        super.onResume();
        if(picking&&!Client.permission())home();
        if(afterPermission!=null){
            Runnable task=afterPermission;afterPermission=null;
            if(Client.permission())task.run();else toast("未授予文件权限，仍可手动输入路径");
        }
        sync();
    }
    @Override protected void onDestroy(){request++;worker.shutdown();listing.shutdownNow();super.onDestroy();}
    void home(){
        if(picking&&search!=null)((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(search.getWindowToken(),0);
        picking=choosingPresets=false;request++;root.removeAllViews();
        selection=null;places.clear();files.clear();visible.clear();
        browser=null;adapter=null;search=null;
        scroller=new ScrollView(this);scroller.setVerticalScrollBarEnabled(false);scroller.setFillViewport(false);
        LinearLayout surface=col();scroller.addView(surface,FILL,WRAP);tall(root,scroller);
        LinearLayout head=row();pad(head,1,4);rowIcon(head,R.drawable.icon,42);
        TextView brand=text("PathDeny",27,fg,true);brand.setLetterSpacing(-.028f);wide(head,brand);
        ImageView prefs=new ImageView(this);prefs.setImageDrawable(glyph(R.drawable.ic_gear,23,fg));
        prefs.setContentDescription("设置");pad(prefs,11,11);click(prefs,Glass.BUTTON,28,this::appSettings);
        head.addView(prefs,dp(46),dp(46));surface.addView(head);gap(surface,15);
        LinearLayout card=col();surface(card,Glass.HERO,29);pad(card,17,15);
        LinearLayout a=row();
        lightDot=new View(this);a.addView(lightDot,dp(10),dp(10));gap(a,8);
        status=text("正在连接媒体存储",18,fg,true);wide(a,status);
        master=new Glass.Toggle(this,night);master.setChecked(policy.enabled);master.setContentDescription("启用拦截");
        master.setOnCheckedChangeListener((v,checked)->{if(checked!=policy.enabled&&!save(new Policy(checked,policy.items)))master.setChecked(policy.enabled);});
        a.addView(master);card.addView(a);
        sub=text("规则保存在本机",13,muted,false);sub.setLineSpacing(dp(4),1);card.addView(sub);
        gap(card,15);LinearLayout tools=row();
        Configuration cfg=getResources().getConfiguration();
        boolean compact=cfg.screenWidthDp<300*cfg.fontScale;
        TextView info=button("查看状态",0,this::diagnosis);if(!compact)prefix(info,R.drawable.ic_pulse,18,fg);
        pad(info,6,9);info.setMinHeight(dp(42));wide(tools,info);gap(tools,9);
        TextView test=button("运行自检",2,this::test);if(!compact)prefix(test,R.drawable.ic_verify,18,accent);
        pad(test,6,9);test.setMinHeight(dp(42));wide(tools,test);card.addView(tools);surface.addView(card);
        gap(surface,17);
        LinearLayout tabs=row();tabs.setBackground(glass(Glass.TRACK,28));pad(tabs,4,4);
        tabDeny=button("",2,()->tab(false));tabSafe=button("",2,()->tab(true));
        wide(tabs,tabDeny);wide(tabs,tabSafe);surface.addView(tabs);gap(surface,11);
        summary=caption("");pad(summary,7,0);surface.addView(summary);gap(surface,12);
        content=col();surface.addView(content);gap(surface,6);
        gap(root,11);
        LinearLayout bar=row();
        TextView manual=button("手动输入",0,this::manual);if(!compact)prefix(manual,R.drawable.ic_edit,17,fg);
        manual.setMinHeight(dp(52));pad(manual,compact?10:15,10);bar.addView(manual);gap(bar,9);
        TextView add=button("选择文件或目录",1,this::choose);if(!compact)prefix(add,R.drawable.ic_plus,19,Color.WHITE);
        add.setMinHeight(dp(52));add.setTextSize(compact?14:15);wide(bar,add);root.addView(bar);
        render();drawStatus();
        if(homeScroll>0){
            final int y=homeScroll;final ScrollView scroll=scroller;
            scroll.post(()->scroll.scrollTo(0,y));
        }
    }
    void page(String label){
        homeScroll=scroller.getScrollY();
        root.removeAllViews();
        LinearLayout r=row();r.addView(button("取消",0,this::home));gap(r,12);
        wide(r,text(label,18,fg,true));root.addView(r);gap(root,10);
    }
    TextView tag(String label){
        TextView v=text(label,12,accent,true);pad(v,10,6);v.setBackground(glass(Glass.BLUE_MIST,16));return v;
    }
    void tab(boolean w){white=w;Source.prefs(this).edit().putBoolean("white",w).apply();render();}
    void render(){
        if(inSubpage())return;
        content.removeAllViews();
        int w=0,d=0;for(char c:policy.items.values())if(Policy.white(c))w++;else d++;
        tabDeny.setText("黑名单  "+d);tabSafe.setText("防删白名单  "+w);
        for(TextView t:new TextView[]{tabDeny,tabSafe}){
            boolean selected=(t==tabSafe)==white;
            t.setTextColor(selected?accent:muted);t.setMinHeight(dp(42));pad(t,6,9);
            t.setTextSize(15);t.setSelected(selected);
            click(t,selected?Glass.SELECTED:0,26,()->tab(t==tabSafe));
        }
        summary.setText(white?"防止删除、移动或改名。默认只保护所选路径。":"允许删除已有文件，阻止在原路径新建或移入。");
        if(white){
            LinearLayout preset=row();click(preset,Glass.BLUE_MIST,23,this::presets);pad(preset,15,13);
            ImageView stack=art(R.drawable.ic_stack);stack.setColorFilter(accent);pad(stack,6,6);
            preset.addView(stack,dp(35),dp(35));gap(preset,10);
            LinearLayout tt=col();tt.addView(text("安卓目录预设",16,fg,true));gap(tt,3);tt.addView(text("2 项必选  ·  12 项可选",12,muted,false));
            wide(preset,tt);TextView choose=text("选择",14,accent,true);
            choose.setCompoundDrawablesRelative(null,null,glyph(R.drawable.ic_right,17,accent),null);
            preset.addView(choose);content.addView(preset);gap(content,11);
        }else if(d>0){
            TextView clean=button("清理全部匹配项",0,this::cleanup);
            prefix(clean,R.drawable.ic_clean,17,accent);clean.setTextColor(accent);
            content.addView(clean,FILL,WRAP);gap(content,10);
        }
        if((white?w:d)==0){
            Configuration config=getResources().getConfiguration();
            boolean shortScreen=config.screenHeightDp<500*config.fontScale;
            LinearLayout empty=col();empty.setGravity(Gravity.CENTER);pad(empty,12,shortScreen?2:16);
            if(!shortScreen){
                empty.addView(art(R.drawable.empty_folder),dp(150),dp(102));gap(empty,10);
            }
            TextView heading=text("黑名单为空",18,fg,true);heading.setGravity(Gravity.CENTER);
            empty.addView(heading);gap(empty,5);
            TextView hint=caption("选择已有路径，或手动输入还没生成的路径。");
            hint.setGravity(Gravity.CENTER);empty.addView(hint);content.addView(empty);
        }else if(!white){
            renderDenyTree();
        }else{
            LinearLayout list=cardList();
            List<String> sorted=new ArrayList<>(policy.items.keySet());sorted.sort(Policy::order);
            for(String p:sorted){
                char type=policy.items.get(p);if(!Policy.white(type))continue;
                if(list.getChildCount()>0)divider(list);
                LinearLayout r=row();pad(r,1,10);
                LinearLayout main=row();
                rowIcon(main,R.drawable.guard,33);
                LinearLayout t=col();pad(t,0,3);
                t.addView(text(p,15,Policy.on(type)?fg:muted,true));gap(t,3);
                wide(main,t);wide(r,main);gap(r,4);
                if(Policy.fixed(p)){
                    t.addView(caption("仅保护目录本身"));r.addView(tag("必选"));list.addView(r);continue;
                }
                String note=!Policy.on(type)?"已暂停":Policy.deep(type)?"包含子项":"仅此路径";
                t.addView(caption(note+"  ·  编辑"));
                click(main,0,14,()->edit(p));
                Switch sw=new Glass.Toggle(this,night);sw.setContentDescription(p);sw.setChecked(Policy.on(type));
                sw.setOnCheckedChangeListener((v,on)->{
                    Map<String,Character> next=copy();next.put(p,Policy.toggle(type,on));save(new Policy(policy.enabled,next));});
                r.addView(sw);list.addView(r);
            }
            content.addView(list);
        }
    }
    private final Set<String> expandedDenyFolders=new HashSet<>();

    private static final class DenyNode {
        final SortedMap<String,DenyNode> children=new TreeMap<>(Policy::compare);
        String rule;
        int size;
    }

    private void renderDenyTree(){
        DenyNode root=new DenyNode();
        for(Map.Entry<String,Character> entry:policy.items.entrySet()){
            if(Policy.white(entry.getValue()))continue;
            String path=entry.getKey();
            DenyNode node=root;
            for(String part:path.substring(1).split("/")){
                node=node.children.computeIfAbsent(part,key->new DenyNode());
                node.size++;
            }
            node.rule=path;
        }
        LinearLayout list=cardList();
        renderDenyChildren(list,root,"",0);
        content.addView(list);
    }

    private void renderDenyChildren(LinearLayout list,DenyNode parent,String base,int depth){
        for(Map.Entry<String,DenyNode> entry:parent.children.entrySet()){
            DenyNode node=entry.getValue();
            String label=(depth==0?"/":"")+entry.getKey();
            // A directory without a rule or multiple branches adds no useful folding level.
            while(node.rule==null&&node.children.size()==1){
                Map.Entry<String,DenyNode> only=node.children.entrySet().iterator().next();
                label+="/"+only.getKey();
                node=only.getValue();
            }
            if(node.children.isEmpty()){
                denyRuleRow(list,label,node.rule,depth);
                continue;
            }
            String path=depth==0?label:base+"/"+label;
            boolean open=expandedDenyFolders.contains(path);
            LinearLayout header=denyTreeRow(list,depth);
            rowIcon(header,R.drawable.folder,29);
            LinearLayout heading=col();
            heading.addView(text(label,15,fg,true));
            gap(heading,3);
            heading.addView(caption(node.size+" 条规则"));
            wide(header,heading);
            gap(header,6);
            ImageView arrow=art(R.drawable.ic_right);
            arrow.setColorFilter(accent);
            arrow.setRotation(open?90:0);
            header.addView(arrow,dp(20),dp(20));
            header.setContentDescription(path+"，"+node.size+" 条规则");
            header.setStateDescription(open?"已展开":"已折叠");
            click(header,0,14,()->{
                if(!expandedDenyFolders.remove(path))expandedDenyFolders.add(path);
                render();
            });
            if(open){
                if(node.rule!=null)denyRuleRow(list,"此目录本身",node.rule,depth+1);
                renderDenyChildren(list,node,path,depth+1);
            }
        }
    }

    private LinearLayout denyTreeRow(LinearLayout list,int depth){
        if(list.getChildCount()>0)divider(list);
        LinearLayout r=row();
        // Keep the rule text and switch usable at deep levels on narrow screens.
        r.setPaddingRelative(dp(1+12*Math.min(depth,3)),dp(8),dp(1),dp(8));
        list.addView(r,FILL,WRAP);
        return r;
    }

    private void denyRuleRow(LinearLayout list,String label,String path,int depth){
        char type=policy.items.get(path);
        LinearLayout r=denyTreeRow(list,depth);
        LinearLayout main=row();
        if(depth==0)rowIcon(main,R.drawable.folder,29);
        LinearLayout title=col();
        title.addView(text(label,15,Policy.on(type)?fg:muted,true));
        gap(title,3);
        String note=!Policy.on(type)?"已暂停":Policy.deep(type)?"包含子项":Policy.pattern(type)?"":"仅此路径";
        if(Policy.pattern(type))note=note.isEmpty()?"通配符":"通配符  ·  "+note;
        title.addView(caption(note+"  ·  编辑"));
        wide(main,title);
        main.setContentDescription(path+"，"+note+"，编辑");
        click(main,0,14,()->edit(path));
        wide(r,main);
        gap(r,4);
        Switch toggle=new Glass.Toggle(this,night);
        toggle.setContentDescription(path);
        toggle.setChecked(Policy.on(type));
        toggle.setOnCheckedChangeListener((view,on)->{
            Map<String,Character> next=copy();
            next.put(path,Policy.toggle(type,on));
            save(new Policy(policy.enabled,next));
        });
        r.addView(toggle);
    }
    Map<String,Character> copy(){return new LinkedHashMap<>(policy.items);}
    boolean save(Policy next){
        if(!Source.prefs(this).edit().putString("snapshot",next.encode()).commit()){toast("规则写入失败");render();return false;}
        policy=next;state=null;render();drawStatus();sync();return true;
    }
    void sync(){
        final int rev=++revision;final Policy current=policy;
        worker.execute(()->{
            Client.Status s=client.sync(current);
            runOnUiThread(()->{if(closed()||rev!=revision)return;state=s;drawStatus();});
        });
    }
    void drawStatus(){
        if(inSubpage())return;
        boolean primary=Client.userZero();
        boolean healthy=state!=null&&state.canTest()&&(state.test==null?state.ready():state.test.allPassed());
        int dot=!primary||!policy.enabled?muted:state==null?accent:healthy?color("#00B981","#39E9AB"):color("#F29A23","#FFB84A");
        GradientDrawable indicator=new GradientDrawable();indicator.setShape(GradientDrawable.OVAL);indicator.setColor(dot);
        indicator.setStroke(dp(.8f),night?0x55ffffff:0x90ffffff);lightDot.setBackground(indicator);
        String[] message=diagnostics(state).split("\n",2);
        status.setText(message[0]);
        sub.setText(primary&&policy.enabled&&state!=null&&!state.connected?"请在 LSPosed 启用模块并重启手机。":message[1]);
    }
    String diagnostics(Client.Status s){
        if(!Client.userZero())return "仅支持主用户\n请切回手机的主用户。";
        if(!policy.enabled)return "拦截已暂停\n打开首页开关后，规则才会执行。";
        if(s==null)return "正在检查连接\n请稍等。";
        if(!s.connected)return "尚未连接\n在 LSPosed 启用 PathDeny，只勾选「媒体存储」或「媒体提供程序」，然后重启手机。";
        if(s.old)return "需要重启手机\n重启后再运行自检。";
        if(!s.same)return "规则尚未同步\n请点「重新检测」。";
        if(s.test==null&&s.ready())return "规则已同步\n已拦截 "+s.hits+" 次。";
        String next=Client.permission()?"请运行自检。":"请先开启文件访问权限，再运行自检。";
        if(s.test==null)return "拦截待验证\n"+next;
        if(s.test.allPassed())return "自检通过\n已验证 5 项文件操作。";
        String result="自检通过 "+s.test.passedCount()+" / 5 项。";
        if(s.test.removed)return "文件删除未拦住\n"+result+" "+next;
        return "部分操作未验证\n"+result+" "+next;
    }
    AlertDialog.Builder sheet(){
        return new AlertDialog.Builder(this,R.style.GlassAlert){
            @Override public AlertDialog show(){
                AlertDialog dialog=super.show();
                finishSheet(dialog);
                return dialog;
            }
        };
    }
    void finishSheet(AlertDialog d){
        Window w=d.getWindow();if(w==null)return;
        boolean blur=false;
        if(Build.VERSION.SDK_INT>=31)try{
            blur=getWindowManager().isCrossWindowBlurEnabled();
            if(blur){
                w.setBackgroundBlurRadius(dp(36));
                w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                WindowManager.LayoutParams params=w.getAttributes();
                params.setBlurBehindRadius(dp(7));w.setAttributes(params);
            }
        }catch(RuntimeException ignored){blur=false;}
        Glass.Panel material=glass(Glass.DIALOG,31);
        if(blur)material.setAlpha(202);
        w.setBackgroundDrawable(material);w.setDimAmount(blur?.20f:night?.48f:.30f);
        w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        w.setGravity(Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        WindowManager.LayoutParams params=w.getAttributes();
        params.y=dp(12);params.width=Math.min(dp(480),getResources().getDisplayMetrics().widthPixels-dp(24));
        w.setAttributes(params);
        w.getDecorView().setClipToOutline(true);
        TextView message=d.findViewById(android.R.id.message);
        if(message!=null){message.setTextColor(fg);message.setLineSpacing(dp(3),1);message.setTextSize(15);}
        int count=0;
        for(int id:new int[]{-1,-2,-3}){Button b=d.getButton(id);if(b!=null&&b.getVisibility()==View.VISIBLE)count++;}
        for(int id:new int[]{-1,-2,-3}){
            Button b=d.getButton(id);if(b==null||b.getVisibility()!=View.VISIBLE)continue;
            boolean primary=id==DialogInterface.BUTTON_POSITIVE;
            boolean red="永久删除".contentEquals(b.getText())||"移除规则".contentEquals(b.getText());
            int ink=red?color("#bb2838","#ff9ca9"):primary?Color.WHITE:accent;
            b.setTextColor(ink);b.setTextSize(14);b.setAllCaps(false);b.setLetterSpacing(0);
            b.setStateListAnimator(null);b.setElevation(0);
            int style=primary&&!red?Glass.BLUE:Glass.FIELD;
            b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x4055afff),glass(style,24),null));
            pad(b,count==3?10:15,9);b.setMinWidth(dp(count==3?62:88));b.setMinimumWidth(dp(count==3?62:88));
            b.setMinHeight(dp(44));b.setMinimumHeight(dp(44));
            if(b.getLayoutParams() instanceof ViewGroup.MarginLayoutParams){
                ViewGroup.MarginLayoutParams m=(ViewGroup.MarginLayoutParams)b.getLayoutParams();
                m.setMargins(dp(3),dp(4),dp(3),dp(8));b.setLayoutParams(m);
            }
        }
        fitActions(d,params.width,count);
    }
    // The framework button bar may scroll the last buttons out of view when text is large.
    // Keep AlertDialog's own buttons, listeners and accessibility semantics.
    void fitActions(AlertDialog dialog,int width,int count){
        if(count==0)return;
        List<Button> actions=new ArrayList<>();
        for(int id:new int[]{DialogInterface.BUTTON_NEUTRAL,DialogInterface.BUTTON_NEGATIVE,DialogInterface.BUTTON_POSITIVE}){
            Button b=dialog.getButton(id);
            if(b!=null&&b.getVisibility()==View.VISIBLE)actions.add(b);
        }
        ViewParent original=actions.get(0).getParent();
        if(!(original instanceof LinearLayout)||!(original.getParent() instanceof ScrollView))return;
        final ScrollView holder=(ScrollView)original.getParent();
        for(Button b:actions)if(b.getParent()!=original)return;
        LinearLayout bar=row();bar.setBaselineAligned(false);
        bar.setPadding(dp(12),dp(10),dp(12),dp(16));
        for(int i=0;i<count;i++){
            Button b=actions.get(i);((LinearLayout)original).removeView(b);
            b.setMinWidth(0);b.setMinimumWidth(0);b.setSingleLine(false);b.setMaxLines(2);
            b.setGravity(Gravity.CENTER);b.setEllipsize(null);pad(b,4,8);
            float weight=count==3&&i==1?2.8f:4f;
            LinearLayout.LayoutParams layout=new LinearLayout.LayoutParams(0,WRAP,weight);
            layout.setMargins(dp(3),0,dp(3),0);bar.addView(b,layout);
        }
        holder.removeView((View)original);
        holder.addView(bar,FILL,WRAP);holder.setVerticalScrollBarEnabled(false);
        bar.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
        holder.setMinimumHeight(bar.getMeasuredHeight());
        holder.scrollTo(0,0);
    }
    void diagnosis(){
        String message=diagnostics(state);
        if(Client.userZero()&&policy.enabled&&state!=null&&state.canTest()&&!state.last.isEmpty()){
            message+="\n\n最近拦截\n"+state.last;
        }
        sheet().setTitle("查看状态").setMessage(message)
            .setNegativeButton("关闭",null).setNeutralButton("文件权限",(d,w)->settings()).setPositiveButton("重新检测",(d,w)->sync()).show();
    }
    ComponentName launcher(){return new ComponentName(this,Policy.APP+".Launcher");}
    boolean iconHidden(){
        return getPackageManager().getComponentEnabledSetting(launcher())==PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
    }
    void appSettings(){
        LinearLayout body=col();pad(body,22,12);
        LinearLayout line=row();pad(line,0,8);wide(line,text("隐藏桌面图标",16,fg,true));
        Switch hide=new Glass.Toggle(this,night);hide.setChecked(iconHidden());hide.setContentDescription("隐藏桌面图标");
        line.addView(hide);click(line,0,10,()->hide.performClick());body.addView(line);
        gap(body,4);body.addView(caption("隐藏后，可从 LSPosed → 模块 → PathDeny 打开模块设置，再关闭此开关恢复图标。"));
        String version="";
        try{version=getPackageManager().getPackageInfo(getPackageName(),0).versionName;}
        catch(PackageManager.NameNotFoundException ignored){}
        gap(body,14);divider(body);gap(body,12);body.addView(caption("PathDeny  "+version+"   ·   LSPosed"));
        sheet().setTitle("应用设置").setView(body)
            .setNegativeButton("取消",null).setPositiveButton("保存",(d,i)->{
                boolean hidden=hide.isChecked();
                if(hidden==iconHidden())return;
                try{
                    getPackageManager().setComponentEnabledSetting(launcher(),
                        hidden?PackageManager.COMPONENT_ENABLED_STATE_DISABLED:PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
                        PackageManager.DONT_KILL_APP);
                    if(iconHidden()!=hidden){toast("桌面图标设置未生效");return;}
                    toast(hidden?"已隐藏图标，可从 LSPosed 模块设置打开":"已恢复桌面图标");
                }catch(RuntimeException e){toast("系统未允许更改桌面图标");}
            }).show();
    }
    void settings(){
        try{startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,Uri.parse("package:"+getPackageName())));}
        catch(Exception e){try{startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));}catch(Exception ex){toast("请从系统设置开启所有文件访问权限");}}
    }
    void access(Runnable task){
        sheet().setTitle("允许访问共享存储")
        .setMessage("浏览目录、清理已有内容和运行自检需要「所有文件访问权限」。仅在本机使用。若只手动添加路径或选择预设，可跳过此权限。")
        .setNegativeButton("稍后",null).setPositiveButton("去设置",(d,w)->{afterPermission=task;settings();}).show();
    }
    void test(){
        if(!Client.userZero()||!policy.enabled||state==null||!state.canTest()){diagnosis();return;}
        if(!Client.permission()){access(this::test);return;}
        sheet().setTitle("运行自检").setMessage("在下载文件夹检查新建、改名和删除是否会被拦截。结束后自动清理测试文件和目录。")
            .setNegativeButton("取消",null).setPositiveButton("开始",(d,i)->{
                Policy p=policy;AlertDialog wait=sheet().setMessage("正在检查共享存储…").setCancelable(false).show();
                worker.execute(()->{
                    String report=client.check(p);
                    runOnUiThread(()->{if(closed())return;wait.dismiss();sheet().setTitle("自检结果").setMessage(report).setPositiveButton("完成",null).show();sync();});
                });
            }).show();
    }
    /** Use the same touch target and state descriptions in all three lists. */
    final class MarkBox extends CheckBox {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path tick=new Path();
        private boolean partial;
        MarkBox(String label,int state,boolean editable){
            super(Home.this);
            setButtonDrawable((Drawable)null);
            setContentDescription(label);setEnabled(editable);setMinWidth(dp(48));setMinHeight(dp(48));
            showState(state);
        }
        void showState(int state){
            partial=state==Selection.PARTIAL;
            setChecked(state==Selection.CHECKED);
            setStateDescription(partial?"部分选中":isChecked()?"已选中":"未选中");
            invalidate();
        }
        @Override protected void onDraw(Canvas canvas){
            float u=getResources().getDisplayMetrics().density;
            float x=getWidth()/2f,y=getHeight()/2f;
            boolean filled=isChecked()||partial;
            paint.setColor(filled?accent:muted);paint.setAlpha(isEnabled()||partial?255:filled?165:80);
            paint.setStrokeWidth(1.9f*u);paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStyle(filled?Paint.Style.FILL:Paint.Style.STROKE);
            float r=(filled?10:9)*u;
            canvas.drawRoundRect(x-r,y-r,x+r,y+r,3.5f*u,3.5f*u,paint);
            if(!filled)return;
            paint.setColor(night?0xff102847:Color.WHITE);paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeJoin(Paint.Join.ROUND);paint.setStrokeWidth(2.15f*u);
            if(partial)canvas.drawLine(x-u*5,y,x+u*5,y,paint);
            else{
                tick.reset();tick.moveTo(x-5*u,y);tick.lineTo(x-1.6f*u,y+3.6f*u);
                tick.lineTo(x+5.3f*u,y-4*u);canvas.drawPath(tick,paint);
            }
        }
    }
    LinearLayout cardList(){
        LinearLayout card=col();surface(card,Glass.CARD,25);pad(card,14,3);return card;
    }
    void section(LinearLayout parent,String title){
        TextView v=text(title,14,muted,true);pad(v,7,10);parent.addView(v);
    }
    MarkBox option(LinearLayout parent,String label,String note,int state,boolean editable,String badge){
        if(parent.getChildCount()>0)divider(parent);
        LinearLayout r=row();pad(r,0,5);
        LinearLayout desc=col();pad(desc,2,6);desc.addView(text(label,15,fg,true));gap(desc,2);desc.addView(caption(note));
        wide(r,desc);
        if(badge!=null){gap(r,4);r.addView(tag(badge));}
        MarkBox c=new MarkBox(label,state,editable);r.addView(c,dp(48),dp(48));
        if(editable)click(r,0,10,()->c.performClick());
        parent.addView(r);return c;
    }
    void presets(){
        choosingPresets=true;page("安卓目录预设");
        root.addView(caption("默认只保护目录本身，里面的文件仍可正常管理。"));
        ScrollView scroll=new ScrollView(this);LinearLayout body=col();
        scroll.addView(body,FILL,WRAP);tall(root,scroll);
        section(body,"必选目录");LinearLayout fixed=cardList();body.addView(fixed);
        option(fixed,"Android","应用数据入口",Selection.CHECKED,false,"必选");
        option(fixed,"Android/data","应用数据目录",Selection.CHECKED,false,"必选");
        section(body,"可选目录  ·  A–Z");LinearLayout list=cardList();body.addView(list);
        Map<String,Character> next=copy();
        TextView saveButton=button("",1,()->{if(update(next))home();});
        Runnable counter=()->{
            int n=0;
            for(String name:Policy.PRESETS){
                Character c=next.get("/"+name);
                if(c!=null&&Policy.white(c)&&Policy.on(c))n++;
            }
            saveButton.setText("保存预设  ·  已选 "+(n+2)+" / "+(Policy.PRESETS.length+2));
        };
        for(int i=0;i<Policy.PRESETS.length;i++){
            String name=Policy.PRESETS[i],path="/"+name;
            Character t=policy.items.get(path);
            boolean other=t!=null&&!Policy.white(t);
            boolean active=!other&&t!=null&&Policy.on(t);
            String note=Policy.LABELS[i]+(other?"  ·  已在黑名单":t!=null&&Policy.deep(t)?"  ·  含子项":"");
            MarkBox check=option(list,name,note,active?Selection.CHECKED:Selection.NONE,!other,null);
            check.setOnCheckedChangeListener((box,on)->{
                check.showState(on?Selection.CHECKED:Selection.NONE);
                if(on)next.put(path,t==null?'P':Policy.toggle(t,true));
                else if(t!=null&&!Policy.on(t))next.put(path,t);
                else next.remove(path);
                counter.run();
            });
        }
        gap(body,4);gap(root,8);saveButton.setMinHeight(dp(50));root.addView(saveButton,FILL,WRAP);counter.run();
    }
    boolean update(Map<String,Character> next){
        try{return save(new Policy(policy.enabled,next));}
        catch(IllegalArgumentException e){toast(e.getMessage());return false;}
    }
    void edit(String p){
        if(Policy.fixed(p))return;
        char type=policy.items.get(p);
        LinearLayout body=col();pad(body,22,10);TextView label=text(p,16,fg,true);label.setTextIsSelectable(true);body.addView(label);
        gap(body,13);CheckBox deep=new CheckBox(this);deep.setTextColor(fg);deep.setTextSize(15);deep.setMinHeight(dp(48));deep.setText("包括全部子项");deep.setChecked(Policy.deep(type));body.addView(deep);
        body.addView(caption(white?"选中后，子项也不能删除、改名或移入。仍可直接修改文件内容。":
            Policy.pattern(type)?"选中后，匹配的目录内也不能新建。清理时会列出匹配项和目录内容。":"选中后，也会阻止在此目录内新建文件和目录。"));
        sheet().setTitle("编辑规则").setView(body)
            .setNeutralButton("移除规则",(d,w)->{Map<String,Character> next=copy();next.remove(p);update(next);})
            .setNegativeButton("取消",null).setPositiveButton("保存",(d,w)->{
                Map<String,Character> next=copy();
                char changed=Policy.pattern(type)?Policy.patternType(deep.isChecked()):Policy.type(white,deep.isChecked());
                next.put(p,Policy.toggle(changed,Policy.on(type)));update(next);
            }).show();
    }
    boolean add(Collection<String> paths,boolean deep){
        Map<String,Character> next=copy();
        for(String p:paths){
            char type=Policy.type(white,deep);
            if(p.indexOf('*')>=0){
                if(white){toast("防删白名单请填写具体路径");return false;}
                p=Policy.standardFolder(p);
                type=Policy.patternType(deep);
                if(p.equals("/*")){toast("不能匹配整个共享存储");return false;}
                if(p.indexOf('*')<p.lastIndexOf('/')||p.contains("**")){
                    toast("通配符 * 只能用在最后一级名称中，不能连写");return false;
                }
                Character old=next.get(p);
                if(old!=null&&!Policy.pattern(old)){toast("已有同名的精确规则，请先移除它");return false;}
            }
            if(Policy.fixed(p)){toast("此目录已固定在防删白名单中");return false;}
            if(!Policy.valid(p,type)){toast("请填写共享存储内的有效路径");return false;}
            if(next.containsKey(p)&&Policy.white(next.get(p))!=white){toast(p+" 已在另一名单中，请先移除");return false;}
            if(next.containsKey(p))type=Policy.toggle(next.get(p),true);
            next.put(p,type);
        }
        return update(next);
    }
    void manual(){
        LinearLayout body=col();pad(body,20,8);
        EditText input=new EditText(this);input.setHint(white?"/Documents/重要文件.pdf":"/Download/.*");input.setSingleLine();inputStyle(input);body.addView(input);gap(body,10);
        body.addView(caption(white?"请填写具体路径，区分大小写。":"最后一级名称可用通配符 *。/Download/.* 只匹配下载目录下以点开头的文件和文件夹。"));
        if(!white){
            gap(body,7);body.addView(caption("清理时会列出匹配项和目录内容，确认后才删除。"));
        }
        CheckBox deep=new CheckBox(this);deep.setTextColor(fg);deep.setTextSize(15);deep.setMinHeight(dp(48));deep.setText("包括全部子项");body.addView(deep);
        AlertDialog d=sheet().setTitle(white?"添加防删路径":"添加禁止创建路径").setView(body).setNegativeButton("取消",null).setPositiveButton("添加",null).show();
        d.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v->{
            String path=Policy.input(input.getText().toString().trim());
            if(add(Collections.singleton(path),deep.isChecked()))d.dismiss();
        });
    }
    void choose(){
        if(!Client.userZero()){toast("仅支持主用户的共享存储");return;}
        if(!Client.permission()){access(this::choose);return;}
        startBrowser();
    }
    void cleanup(){
        if(!Client.userZero()){toast("仅支持主用户的共享存储");return;}
        if(!Client.permission()){access(this::cleanup);return;}
        showCleanup();
    }
    private boolean scanning,deleting;
    void showCleanup(){
        if(scanning||deleting||white||inSubpage())return;
        scanning=true;
        final long token=++request;final Policy rules=policy;
        AlertDialog busy=sheet().setMessage("正在检查黑名单…").setNegativeButton("取消",null).show();
        Future<?> scan=listing.submit(()->{
            try{
                Cleanup plan=Cleanup.scanAll(Client.root().toPath(),rules);
                runOnUiThread(()->{
                    if(closed()||token!=request||!busy.isShowing())return;
                    busy.dismiss();
                    if(plan.entries.isEmpty()){
                        toast(plan.skipped==0?"暂无可清理内容":"没有可清理的内容，已跳过受保护或无法读取的路径");
                    }else confirmCleanup(plan);
                });
            }catch(IOException|RuntimeException e){
                runOnUiThread(()->{
                    if(closed()||token!=request||!busy.isShowing())return;
                    busy.dismiss();
                    toast(e instanceof Cleanup.LimitException?e.getMessage():"无法检查文件，请确认存储权限");
                });
            }
        });
        busy.setOnDismissListener(d->{scanning=false;scan.cancel(true);});
    }
    void confirmCleanup(Cleanup plan){
        LinearLayout body=col();pad(body,19,7);
        int total=plan.entries.size();
        String size=android.text.format.Formatter.formatShortFileSize(this,plan.bytes);
        body.addView(text((total-plan.folders)+" 个文件  ·  "+plan.folders+" 个目录  ·  "+size,15,fg,true));
        gap(body,6);
        body.addView(text("以下内容将永久删除，黑名单规则保留。",14,amber,true));
        if(plan.matched>0)body.addView(caption("含通配符匹配项，匹配目录内的内容也会删除。"));
        if(plan.skipped>0)body.addView(caption("已跳过 "+plan.skipped+" 个受保护或无法读取的路径。"));
        gap(body,10);
        ListView paths=new ListView(this);
        paths.setAdapter(new BaseAdapter(){
            public int getCount(){return total;}
            public Object getItem(int i){return plan.entries.get(i);}
            public long getItemId(int i){return i;}
            public View getView(int i,View recycled,ViewGroup parent){
                Cleanup.Item item=plan.entries.get(i);
                TextView t=recycled instanceof TextView?(TextView)recycled:text("",14,fg,false);
                t.setText((item.directory?"目录  ":"文件  ")+item.relative);pad(t,1,10);return t;
            }
        });
        body.addView(paths,FILL,Math.min(dp(260),Math.min(getResources().getDisplayMetrics().heightPixels/3,dp(60)*Math.min(6,total))));
        AlertDialog dialog=sheet().setTitle("确认永久删除？").setView(body)
            .setNegativeButton("取消",null).setPositiveButton("永久删除",(d,i)->deleteReviewed(plan)).show();
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setTextColor(color("#AF3028","#FFAA9C"));
    }
    void deleteReviewed(Cleanup plan){
        if(deleting||closed()||white||inSubpage()||!Client.userZero()||!Client.permission()){
            toast("请检查文件权限后重新清理");return;
        }
        deleting=true;
        AlertDialog busy=sheet().setCancelable(false).setMessage("正在清理…").show();
        listing.execute(()->{
            String message;
            try{
                Cleanup.Result result=plan.execute(Source.current(this));
                message="已删除 "+result.deleted+" 项"+(result.skipped==0?"":"，跳过 "+result.skipped+" 项（已变化或无权限）")+"。黑名单规则已保留。";
            }catch(IOException|RuntimeException e){message="内容或权限有变化，清理已停止。请重新预览。";}
            String report=message;
            runOnUiThread(()->{
                if(closed())return;
                deleting=false;busy.dismiss();toast(report);
            });
        });
    }
    final class FileRow extends LinearLayout {
        final ImageView badge;final TextView name,note,arrow;
        final MarkBox mark;
        Node node;
        FileRow(){
            super(Home.this);setOrientation(HORIZONTAL);setGravity(Gravity.CENTER_VERTICAL);pad(this,11,6);
            badge=art(R.drawable.folder);addView(badge,dp(33),dp(33));gap(this,11);
            LinearLayout desc=col();name=text("",15,fg,false);name.setMaxLines(2);name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            desc.addView(name);note=caption("");desc.addView(note);wide(this,desc);
            arrow=text("›",21,muted,false);addView(arrow);
            mark=new MarkBox("",Selection.NONE,true);addView(mark,dp(48),dp(48));
            mark.setOnClickListener(v->{
                selection.set(node.path,mark.isChecked());
                bind(node);count();
            });
            setOnClickListener(v->{if(node.dir)open(node.path);else if(mark.isEnabled())mark.performClick();});
        }
        void bind(Node n){
            node=n;name.setText(n.name);badge.setImageResource(n.dir?R.drawable.folder:R.drawable.paper);
            badge.setContentDescription(n.dir?"目录":"文件");
            arrow.setVisibility(n.dir?VISIBLE:GONE);
            int state=selection.state(n.path);boolean can=selection.editable(n.path);
            mark.setEnabled(can);mark.showState(state);mark.setContentDescription("选择 "+n.name);
            Character t=policy.items.get(n.path);
            String label="";
            if(Policy.fixed(n.path))label="白名单必选";
            else if(t!=null&&Policy.white(t)!=white)label=white?"已在黑名单":"已在白名单";
            else if(!can)label="不可选择";
            else if(t!=null&&state!=Selection.CHECKED)label="待移除规则";
            else if(t!=null)label=(!Policy.on(t)?"已暂停":white?"已在白名单":"已在黑名单")+(Policy.deep(t)?" · 含子项":"");
            else if(state==Selection.CHECKED)label="待添加";
            if(state==Selection.PARTIAL)label+=(label.isEmpty()?"":" · ")+"部分子项已选";
            note.setText(label);note.setVisibility(label.isEmpty()?GONE:VISIBLE);
            note.setTextColor(state==Selection.PARTIAL?accent:muted);
        }
    }
    void startBrowser(){
        picking=true;selection=new Selection(policy,white);places.clear();loaded=false;
        page(white?"选择防删路径":"选择禁止创建路径");
        LinearLayout nav=row();up=button("上一级",2,this::upOne);nav.addView(up);gap(nav,9);
        crumb=text("",14,fg,true);crumb.setMaxLines(2);crumb.setEllipsize(TextUtils.TruncateAt.START);wide(nav,crumb);root.addView(nav);
        gap(root,8);search=new EditText(this);search.setHint("搜索当前目录，含隐藏项");search.setSingleLine();search.setTextSize(15);
        inputStyle(search);search.setBackground(glass(Glass.BUTTON,25));prefix(search,R.drawable.ic_search,19,muted);root.addView(search,FILL,WRAP);gap(root,7);
        TextView tip=caption("点目录进入。− 表示已选子项，取消勾选只移除规则。");pad(tip,5,2);root.addView(tip);gap(root,7);
        browser=new ListView(this);surface(browser,Glass.CARD,24);browser.setClipToOutline(true);browser.setDivider(new ColorDrawable(line));browser.setDividerHeight(1);browser.setCacheColorHint(0);
        adapter=new BaseAdapter(){
            public int getCount(){return visible.size();}
            public Object getItem(int i){return visible.get(i);}
            public long getItemId(int i){return i;}
            public View getView(int i,View convert,ViewGroup parent){
                FileRow row=convert instanceof FileRow?(FileRow)convert:new FileRow();
                row.bind(visible.get(i));return row;
            }
        };
        browser.setAdapter(adapter);tall(root,browser);
        TextView missing=caption("正在读取…");missing.setGravity(Gravity.CENTER);tall(root,missing);browser.setEmptyView(missing);
        search.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int i,int j,int k){}
            public void onTextChanged(CharSequence s,int i,int j,int k){
                if(switching||!picking||!loaded)return;
                filter(null);
            }
            public void afterTextChanged(Editable e){}
        });
        gap(root,6);picked=button("保存更改",1,()->{
            if(selection.added()+selection.removed()==0)return;
            if(update(selection.result())){home();toast("已更新规则，文件未改动");}
        });picked.setMinHeight(dp(49));root.addView(picked,FILL,WRAP);count();open("/");
    }
    void count(){
        int a=selection.added(),r=selection.removed();
        picked.setEnabled(a+r>0);picked.setAlpha(a+r==0?0.55f:1f);
        picked.setText(a+r==0?"保存更改":"保存  ·  新增 "+a+"  移除 "+r);
    }
    void upOne(){
        int i=currentFolder.lastIndexOf('/');
        open(i<=0?"/":currentFolder.substring(0,i));
    }
    static final class Place {
        final String query,anchor;
        final int index,offset;
        Place(String s,String a,int i,int y){query=s;anchor=a;index=i;offset=y;}
    }
    private void remember(){
        if(!loaded)return;
        int first=Math.max(0,browser.getFirstVisiblePosition());
        View top=browser.getChildAt(0);
        String anchor=first<visible.size()?visible.get(first).path:null;
        places.put(currentFolder,new Place(search.getText().toString(),anchor,first,
            top==null?0:top.getTop()-browser.getPaddingTop()));
    }
    private void filter(Place place){
        String query=search.getText().toString();
        String term=query.toLowerCase(Locale.ROOT);
        visible.clear();
        for(Node n:files)if(n.name.toLowerCase(Locale.ROOT).contains(term))visible.add(n);
        int index=0,y=0;
        if(place!=null&&place.query.equals(query)&&!visible.isEmpty()){
            index=Math.min(place.index,visible.size()-1);y=place.offset;
            for(int i=0;i<visible.size();i++)if(visible.get(i).path.equals(place.anchor)){index=i;break;}
        }
        adapter.notifyDataSetChanged();
        if(!visible.isEmpty())browser.setSelectionFromTop(index,y);
    }
    static final class Node{
        final String name,path;final boolean dir;
        Node(String s,String p,boolean d){name=s;path=p;dir=d;}
    }
    void open(String p){
        remember();loaded=false;
        final long token=++request;currentFolder=p;
        final Place place=places.get(p);
        up.setEnabled(!p.equals("/"));up.setAlpha(up.isEnabled()?1f:0.4f);
        crumb.setText(p.equals("/")?"内部共享存储":p);
        files.clear();visible.clear();adapter.notifyDataSetChanged();
        switching=true;search.setText(place==null?"":place.query);switching=false;search.clearFocus();
        ((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(search.getWindowToken(),0);
        TextView missing=(TextView)browser.getEmptyView();missing.setText("正在读取…");
        listing.execute(()->{
            List<Node> found=new ArrayList<>();String error="此目录为空或没有匹配项";
            try{
                File base=Client.root().getCanonicalFile();
                File folder=new File(base,p.substring(1)).getCanonicalFile();
                if(!folder.equals(base)&&!folder.getPath().startsWith(base.getPath()+"/"))throw new IOException();
                File[] ff=folder.listFiles();
                if(ff==null)error="系统限制访问该目录";
                else for(File f:ff){
                    if(Thread.interrupted())return;
                    if(Files.isSymbolicLink(f.toPath()))continue;
                    found.add(new Node(f.getName(),(p.equals("/")?"":p)+"/"+f.getName(),f.isDirectory()));
                }
                found.sort((a,b)->a.dir==b.dir?Policy.compare(a.name,b.name):(a.dir?-1:1));
            }catch(Exception e){error="目录无法读取";}
            String msg=error;
            runOnUiThread(()->{
                if(closed()||!picking||request!=token)return;
                files.clear();files.addAll(found);missing.setText(msg);loaded=true;filter(place);
            });
        });
    }
    @Override public void onBackPressed(){
        if(picking){if(currentFolder.equals("/"))home();else upOne();}
        else if(choosingPresets)home();
        else super.onBackPressed();
    }
}
