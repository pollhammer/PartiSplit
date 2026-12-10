package org.pollhammer.partisplit;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.pdf.*;
import android.net.Uri;
import android.os.*;
import android.provider.*;
import android.view.*;
import android.widget.*;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    private static final int PICK_PDF=10, PICK_FOLDER=11;
    private static final int INK=0xff203044;
    private static final float MIN_ZOOM=1f;
    private static final String POLICY_ASSET="file:///android_asset/privacy-policy.html";
    private static final String SUPPORT_EMAIL="partisplit@pollhammer.org";
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private File root, project;
    private String title="";
    private int pageIndex=0, pageCount=0;
    private final TreeMap<Integer,PageData> pages=new TreeMap<>();
    private Bitmap preview;
    private LinearLayout editor;
    private TextView status, pageLabel, hint;
    private ScoreView score;
    private Button previous, next, zoomOut;
    private boolean addMode=false, busy=false;
    private int selected=-1;
    private float zoom=MIN_ZOOM;
    private ScrollView scroll;
    private HorizontalScrollView horizontal;
    private ProgressDialog activeProgress;
    private boolean vectorMode=true;
    private int progressBase=0, progressTotal=1;
    private TextView progressLabel;
    private boolean pairMode=false;
    private String languageCode="en";
    private ArrayList<String> pendingExportParts=new ArrayList<>();
    private String pendingExportProject="";
    private String tr(String de,String en){return Languages.translate(languageCode,de,en);}
    @Override protected void attachBaseContext(Context base){String lang=base.getSharedPreferences("partisplit_settings",0).getString("language","en");android.content.res.Configuration cfg=new android.content.res.Configuration(base.getResources().getConfiguration());cfg.setLocale(Locale.forLanguageTag(lang));super.attachBaseContext(base.createConfigurationContext(cfg));}
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);out.putFloat("zoom",zoom);out.putInt("selected",selected);out.putStringArrayList("exportParts",pendingExportParts);out.putString("exportProject",pendingExportProject);}
    private void chooseLanguage(){if(busy)return;new AlertDialog.Builder(this).setTitle(tr("Sprache","Language")).setSingleChoiceItems(Languages.LABELS,Languages.index(languageCode),(d,w)->{d.dismiss();String next=Languages.CODES[w];if(!next.equals(languageCode)){save();getSharedPreferences("partisplit_settings",0).edit().putString("language",next).commit();recreate();}}).setNegativeButton(tr("Abbrechen","Cancel"),null).show();}

    private static class PageData {
        final ArrayList<Float> cuts=new ArrayList<>();
        final ArrayList<String> names=new ArrayList<>();
        boolean initialized=false;
        PageData(){names.add("");}
        float top(int i){return i==0?0:cuts.get(i-1);}
        float bottom(int i){return i==cuts.size()?1:cuts.get(i);}
        int segment(float y){int i=0;while(i<cuts.size() && y>=cuts.get(i))i++;return i;}
        void insert(float y){int i=segment(y);if(y-top(i)<.008f || bottom(i)-y<.008f)return;cuts.add(i,y);names.add(i+1,"");}
        void remove(int i){if(i>=0 && i<cuts.size()){cuts.remove(i);String right=names.remove(i+1);if(names.get(i).isEmpty())names.set(i,right);}}
        void reset(List<Float> list){cuts.clear();cuts.addAll(list);names.clear();for(int i=0;i<=cuts.size();i++)names.add("");initialized=true;}
    }
    @Override public void onCreate(Bundle b){super.onCreate(b);languageCode=Languages.CODES[Languages.index(getSharedPreferences("partisplit_settings",0).getString("language","en"))];if(b!=null){zoom=b.getFloat("zoom",MIN_ZOOM);ArrayList<String> restored=b.getStringArrayList("exportParts");if(restored!=null)pendingExportParts=restored;pendingExportProject=b.getString("exportProject","");}root=new File(getFilesDir(),"projects");root.mkdirs();com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(getApplicationContext());vectorMode=getPreferences(0).getBoolean("vector",true);pairMode=getPreferences(0).getBoolean("pairs",false);buildUI();String last=getPreferences(0).getString("last","");if(!last.isEmpty()){File dir=new File(root,last);if(dir.isDirectory())try{openProject(dir);}catch(Exception e){error(e);}}if(b!=null&&project!=null){selected=Math.max(-1,Math.min(current().names.size()-1,b.getInt("selected",-1)));score.invalidate();}}
    private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
    private LinearLayout row(){LinearLayout r=new LinearLayout(this);r.setOrientation(LinearLayout.HORIZONTAL);r.setGravity(Gravity.CENTER_VERTICAL);return r;}
    private TextView text(String s,int size){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(INK);return t;}
    private Button button(LinearLayout parent,String name,Runnable action){Button b=new Button(this);b.setText(name);b.setAllCaps(false);b.setTextSize(12);b.setMinHeight(dp(38));b.setMinimumHeight(dp(38));b.setPadding(dp(3),0,dp(3),0);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xffe0ece9));b.setOnClickListener(v->{if(!busy)action.run();});parent.addView(b,new LinearLayout.LayoutParams(0,-2,1));return b;}
    private void navigationButton(LinearLayout parent,String name,Runnable action){
        Button b=button(parent,name,action);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xffacd1cb));
        b.setTextColor(INK);
    }
    private void applySystemBarInsets(View layout){
        if(Build.VERSION.SDK_INT<35)return;
        WindowInsetsController controller=getWindow().getInsetsController();
        if(controller!=null){
            int lightBars=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            controller.setSystemBarsAppearance(lightBars,lightBars);
        }
        layout.setOnApplyWindowInsetsListener((view,insets)->{
            android.graphics.Insets safe=insets.getInsets(
                WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            view.setPadding(dp(8)+safe.left,dp(5)+safe.top,dp(8)+safe.right,dp(5)+safe.bottom);
            return insets;
        });
        layout.requestApplyInsets();
    }
    private void buildUI(){
        LinearLayout layout=new LinearLayout(this);layout.setOrientation(1);layout.setPadding(dp(8),dp(5),dp(8),dp(5));layout.setBackgroundColor(0xfff2f5f5);setContentView(layout);
        applySystemBarInsets(layout);
        LinearLayout header=row();layout.addView(header);TextView heading=text("PartiSplit - "+BuildConfig.VERSION_NAME,20);heading.setTypeface(null,Typeface.BOLD);header.addView(heading,new LinearLayout.LayoutParams(0,-2,1));Button language=new Button(this);language.setText(Languages.SHORT[Languages.index(languageCode)]);language.setAllCaps(false);language.setTextSize(12);language.setMinWidth(dp(44));language.setMinimumWidth(dp(44));language.setMinHeight(dp(34));language.setMinimumHeight(dp(34));language.setPadding(dp(6),0,dp(6),0);language.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xffe0ece9));language.setContentDescription(tr("Sprache auswählen","Select language"));language.setOnClickListener(v->chooseLanguage());header.addView(language,new LinearLayout.LayoutParams(-2,-2));
        status=text(tr("Partitur öffnen · Alles bleibt auf dem Gerät","Open a score · Everything stays on your device"),12);status.setSingleLine(true);status.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);layout.addView(status);
        LinearLayout top=row();layout.addView(top);navigationButton(top,tr("PDF öffnen","Open PDF"),this::pickPdf);navigationButton(top,tr("Projekte","Projects"),this::showProjects);navigationButton(top,tr("Menü","Menu"),this::menu);
        editor=new LinearLayout(this);editor.setOrientation(1);layout.addView(editor,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout nav=row();editor.addView(nav);previous=button(nav,tr("‹ Seite","‹ Page"),()->go(pageIndex-1));pageLabel=text("",14);pageLabel.setGravity(Gravity.CENTER);nav.addView(pageLabel,new LinearLayout.LayoutParams(0,-2,1));pageLabel.setOnClickListener(v->jump());next=button(nav,tr("Seite ›","Page ›"),()->go(pageIndex+1));zoomOut=button(nav,"− Zoom",()->setZoom(zoom/1.3f));zoomOut.setEnabled(zoom>MIN_ZOOM);button(nav,"+ Zoom",()->setZoom(zoom*1.3f));
        LinearLayout bar=row();editor.addView(bar);button(bar,tr("Erkennen","Detect"),()->new AlertDialog.Builder(this).setTitle(tr("Diese Seite neu erkennen?","Detect staves on this page again?")).setMessage(tr("Vorhandene Trennlinien und Namen dieser Seite werden ersetzt.","Existing separators and names on this page will be replaced.")).setNegativeButton(tr("Abbrechen","Cancel"),null).setPositiveButton(tr("Erkennen","Detect"),(d,w)->{PageData p=current();p.reset(detect(preview));selected=-1;changed();}).show());button(bar,tr("+ Linie","+ Line"),()->{addMode=!addMode;refreshHint();});button(bar,tr("− Linie","− Line"),this::removeLine);
        LinearLayout namesBar=row();editor.addView(namesBar);button(namesBar,tr("Stimmenfolge","Part sequence"),this::nameSequence);button(namesBar,tr("Stimme","Part"),this::rename);button(namesBar,tr("Leeren","Clear"),()->new AlertDialog.Builder(this).setMessage(tr("Alle Trennlinien und Namen dieser Seite löschen?","Delete all separators and names on this page?")).setNegativeButton(tr("Nein","No"),null).setPositiveButton(tr("Ja","Yes"),(d,w)->{current().reset(Collections.emptyList());selected=0;changed();}).show());
        hint=text("",12);editor.addView(hint);refreshHint();
        scroll=new ScrollView(this);scroll.setFillViewport(false);editor.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));horizontal=new HorizontalScrollView(this);horizontal.setFillViewport(true);scroll.addView(horizontal,new ScrollView.LayoutParams(-1,-2));score=new ScoreView();horizontal.addView(score,new HorizontalScrollView.LayoutParams(-2,-2));horizontal.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if(r-l!=or-ol)score.requestLayout();});progressLabel=text("",12);editor.addView(progressLabel);
        LinearLayout foot=row();editor.addView(foot);button(foot,tr("Vorschau","Preview"),this::choosePreview);button(foot,tr("PDF exportieren","Export PDF"),this::chooseExport);
        editor.setVisibility(View.GONE);
    }
    private void refreshHint(){hint.setText(addMode?tr("Tippe auf die gewünschte neue Trennlinie.","Tap where you want to add the new separator."):tr("Abschnitt antippen · Linie ziehen · zweimal tippen zum Benennen","Tap a section · Drag a line · Double-tap to name"));}
    private void help(){new AlertDialog.Builder(this).setTitle(tr("So funktioniert PartiSplit","How PartiSplit works")).setMessage(tr("1. Partitur als PDF öffnen. Notensysteme werden näherungsweise erkannt.\n\n2. Trennlinien durch Ziehen verschieben, mit + ergänzen oder mit − entfernen. Abschnitt antippen und benennen. Unter Stimmenfolge lassen sich wiederkehrende Instrumente automatisch zuweisen.\n\n3. Titel oder gemeinsame Angaben als 'all' benennen, damit sie in alle Stimmen kopiert werden. 'skip' lässt einen Abschnitt weg. Nicht benannte Abschnitte werden ebenfalls ausgelassen.\n\n4. Vorschau oder PDF-Export wählen. Die fertigen PDFs werden in den gewählten Ordner geschrieben.\n\nÄnderungen werden lokal gespeichert. Die Erkennung ist eine Näherung; kontrolliere jede Seite. Kein Internet, keine Anmeldung.","1. Open a PDF score. Staff boundaries are detected approximately.\n\n2. Drag separators, add them with + or remove them with −. Tap a section and assign a name. Part sequence can automatically assign recurring instruments.\n\n3. Name titles or shared content 'all' to include them in every part. Use 'skip' to omit a section. Unnamed sections are also omitted.\n\n4. Choose Preview or Export PDF, then select an individual part or all parts for export. The PDFs are saved to the selected folder.\n\nChanges are saved locally. Detection is approximate; check every page. No internet, no account.")).setPositiveButton(tr("OK","OK"),null).show();}
    private void pickPdf(){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("application/pdf");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,PICK_PDF);}
    private void chooseExport(){if(!checkLabels())return;String[] names=parts().toArray(new String[0]);String[] options=new String[names.length+1];options[0]=tr("Alle Stimmen","All parts");System.arraycopy(names,0,options,1,names.length);new AlertDialog.Builder(this).setTitle(tr("Stimme für den Export auswählen","Select part to export")).setItems(options,(d,w)->{pendingExportParts.clear();if(w==0)pendingExportParts.addAll(Arrays.asList(names));else pendingExportParts.add(names[w-1]);pendingExportProject=project.getName();confirmExport();}).setNegativeButton(tr("Abbrechen","Cancel"),null).show();}
    private void confirmExport(){if(pendingExportParts.isEmpty()||project==null)return;int missing=pageCount-pages.size();int empty=0;for(PageData p:pages.values())for(String n:p.names)if(n.isEmpty())empty++;if(missing>0||empty>0){new AlertDialog.Builder(this).setTitle(tr("Unvollständige Partitur","Incomplete score")).setMessage(missing+tr(" noch nicht bearbeitete Seiten, "," unprocessed pages, ")+empty+tr(" unbenannte Abschnitte. Diese werden beim Export ausgelassen."," unnamed sections. These will be omitted from the export.")).setNegativeButton(tr("Abbrechen","Cancel"),(d,w)->pendingExportParts.clear()).setPositiveButton(tr("Trotzdem exportieren","Export anyway"),(d,w)->launchFolder()).show();return;}launchFolder();}
    private void launchFolder(){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);startActivityForResult(i,PICK_FOLDER);}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(result!=RESULT_OK || data==null || data.getData()==null){if(request==PICK_FOLDER){pendingExportParts.clear();pendingExportProject="";}return;}Uri uri=data.getData();if(request==PICK_PDF)importPdf(uri);else if(request==PICK_FOLDER){if(project==null||!project.getName().equals(pendingExportProject)||pendingExportParts.isEmpty()){toast(tr("Bitte Stimmen erneut auswählen","Please select the parts again"));return;}export(uri);}}
    private void importPdf(Uri uri){String name=tr("Partitur","Score");try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst())name=c.getString(0);}catch(Exception ignored){}final String label=name;final File dir=new File(root,UUID.randomUUID().toString());dir.mkdirs();runTask(tr("PDF wird importiert …","Importing PDF …"),()->{try(InputStream in=getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(new File(dir,"score.pdf"))){if(in==null)throw new IOException(tr("Datei nicht verfügbar","File unavailable"));byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)out.write(b,0,n);}try(PdfRenderer r=renderer(dir)){if(r.getPageCount()==0)throw new IOException(tr("Leere PDF","Empty PDF"));}JSONObject j=new JSONObject();j.put("title",label);j.put("page",0);j.put("pages",new JSONObject());writeJson(dir,j);return dir;},v->{try{openProject(v);}catch(Exception e){error(e);}});}
    private PdfRenderer renderer(File dir)throws IOException {ParcelFileDescriptor fd=ParcelFileDescriptor.open(new File(dir,"score.pdf"),ParcelFileDescriptor.MODE_READ_ONLY);try{return new PdfRenderer(fd);}catch(RuntimeException e){fd.close();throw e;}}
    private Bitmap render(File dir,int index,int width)throws IOException {try(PdfRenderer r=renderer(dir);PdfRenderer.Page p=r.openPage(index)){return renderPage(p,width);}}
    private static Bitmap renderPage(PdfRenderer.Page p,int width){int h=Math.max(1,Math.round(width*(float)p.getHeight()/p.getWidth()));if((long)width*h>14000000L){double scale=Math.sqrt(14000000.0/(width*(double)h));width=Math.max(1,(int)(width*scale));h=Math.max(1,(int)(h*scale));}Bitmap b=Bitmap.createBitmap(width,h,Bitmap.Config.ARGB_8888);b.eraseColor(Color.WHITE);p.render(b,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);return b;}
    private List<Float> detect(Bitmap b){if(b==null)return Collections.emptyList();int w=b.getWidth(),h=b.getHeight();int[] pix=new int[w*h];b.getPixels(pix,0,w,0,0,w,h);List<Float> lines=StaffDetector.detect(pix,w,h);if(!pairMode)return lines;ArrayList<Float> result=new ArrayList<>();for(int i=1;i<lines.size();i+=2)result.add(lines.get(i));return result;}
    private PageData current(){PageData p=pages.get(pageIndex);if(p==null){p=new PageData();pages.put(pageIndex,p);}return p;}
    private void openProject(File dir)throws Exception {JSONObject j=new JSONObject(readText(new File(dir,"layout.json")));TreeMap<Integer,PageData> loaded=new TreeMap<>();JSONObject all=j.optJSONObject("pages");if(all!=null){Iterator<String> it=all.keys();while(it.hasNext()){String k=it.next();JSONObject obj=all.getJSONObject(k);PageData p=new PageData();JSONArray cuts=obj.getJSONArray("cuts"),names=obj.getJSONArray("names");p.cuts.clear();p.names.clear();for(int i=0;i<cuts.length();i++)p.cuts.add((float)cuts.getDouble(i));for(int i=0;i<names.length();i++)p.names.add(names.getString(i));if(p.names.size()!=p.cuts.size()+1)throw new IOException(tr("Ungültige Projektdaten","Invalid project data"));p.initialized=true;loaded.put(Integer.parseInt(k),p);}}int count;try(PdfRenderer r=renderer(dir)){count=r.getPageCount();}project=dir;title=j.optString("title",tr("Partitur","Score"));pages.clear();pages.putAll(loaded);pageCount=count;getPreferences(0).edit().putString("last",dir.getName()).apply();editor.setVisibility(View.VISIBLE);go(Math.max(0,Math.min(count-1,j.optInt("page",0))));}
    private void go(int index){if(project==null||index<0||index>=pageCount)return;try{Bitmap b=render(project,index,1200);if(preview!=null)preview.recycle();preview=b;pageIndex=index;PageData p=current();if(!p.initialized)p.reset(detect(b));selected=-1;addMode=false;refreshHint();previous.setEnabled(index>0);next.setEnabled(index<pageCount-1);pageLabel.setText((index+1)+" / "+pageCount);status.setText(title+tr(" · lokal gespeichert"," · saved locally"));scroll.scrollTo(0,0);horizontal.scrollTo(0,0);score.requestLayout();score.invalidate();save();updateCoverage();}catch(Exception e){error(e);}}
    private void jump(){if(project==null||busy)return;EditText e=new EditText(this);e.setInputType(2);e.setText(String.valueOf(pageIndex+1));new AlertDialog.Builder(this).setTitle(tr("Seite 1–","Page 1–")+pageCount).setView(e).setPositiveButton(tr("Öffnen","Open"),(d,w)->{try{go(Integer.parseInt(e.getText().toString())-1);}catch(Exception ex){error(ex);}}).setNegativeButton(tr("Abbrechen","Cancel"),null).show();}
    private void showProjects(){File[] dirs=root.listFiles(f->f.isDirectory()&&new File(f,"layout.json").exists());if(dirs==null||dirs.length==0){toast(tr("Noch keine Projekte","No projects yet"));return;}Arrays.sort(dirs,(a,b)->Long.compare(new File(b,"layout.json").lastModified(),new File(a,"layout.json").lastModified()));String[] labels=new String[dirs.length];for(int i=0;i<dirs.length;i++){try{labels[i]=new JSONObject(readText(new File(dirs[i],"layout.json"))).optString("title",tr("Partitur","Score"));}catch(Exception e){labels[i]=dirs[i].getName();}}new AlertDialog.Builder(this).setTitle(tr("Lokale Projekte (","Local projects (")+dirs.length+")").setItems(labels,(d,w)->new AlertDialog.Builder(this).setTitle(labels[w]).setItems(new String[]{tr("Öffnen","Open"),tr("Projekt umbenennen","Rename project"),tr("Projekt löschen","Delete project")},(q,k)->{if(k==0){try{openProject(dirs[w]);}catch(Exception e){error(e);}}else if(k==1)renameProject(dirs[w],labels[w]);else confirmDelete(new File[]{dirs[w]});}).show()).setNeutralButton(tr("Alle löschen","Delete all"),(d,w)->confirmDelete(dirs)).setNegativeButton(tr("Schließen","Close"),null).show();}
    private void renameProject(File dir,String old){EditText e=new EditText(this);e.setSingleLine();e.setText(old);new AlertDialog.Builder(this).setTitle(tr("Projektname","Project name")).setView(e).setPositiveButton(tr("Speichern","Save"),(d,w)->{String n=e.getText().toString().trim();if(n.isEmpty())return;try{JSONObject j=new JSONObject(readText(new File(dir,"layout.json")));j.put("title",n);writeJson(dir,j);if(dir.equals(project)){title=n;status.setText(title+tr(" · lokal gespeichert"," · saved locally"));}}catch(Exception ex){error(ex);}}).setNegativeButton(tr("Abbrechen","Cancel"),null).show();}
    private void confirmDelete(File[] dirs){new AlertDialog.Builder(this).setTitle(dirs.length==1?tr("Projekt löschen?","Delete project?"):tr("Alle lokalen Projekte löschen?","Delete all local projects?")).setMessage(tr("Die internen PDF-Kopien und Bearbeitungen werden dauerhaft gelöscht. Originaldateien und bereits exportierte PDFs bleiben erhalten.","The internal PDF copies and edits will be permanently deleted. Original files and previously exported PDFs will be kept.")).setNegativeButton(tr("Abbrechen","Cancel"),null).setPositiveButton(tr("Endgültig löschen","Delete permanently"),(d,w)->{boolean active=false;for(File f:dirs)if(f.equals(project))active=true;if(active){project=null;pages.clear();pageCount=0;selected=-1;getPreferences(0).edit().remove("last").apply();if(preview!=null){preview.recycle();preview=null;}editor.setVisibility(View.GONE);status.setText(tr("Partitur öffnen · Alles bleibt auf dem Gerät","Open a score · Everything stays on your device"));}runTask(tr("Lokale Projekte werden gelöscht …","Deleting local projects …"),()->{int done=0;for(File f:dirs){deleteTree(f);progress(++done,dirs.length,tr("Projekte gelöscht","Projects deleted"));}return done;},n->toast(n+tr(" Projekt(e) gelöscht"," project(s) deleted")));}).show();}
    private void deleteTree(File f)throws IOException{File[] children=f.listFiles();if(children!=null)for(File c:children)deleteTree(c);if(f.exists()&&!f.delete())throw new IOException(tr("Löschen fehlgeschlagen: ","Deletion failed: ")+f.getName());}
    private void updateCoverage(){if(progressLabel==null)return;int n=0;for(PageData p:pages.values()){boolean complete=p.initialized;for(String s:p.names)if(s.isEmpty())complete=false;if(complete)n++;}progressLabel.setText(tr("Bearbeitet: ","Completed: ")+n+" / "+pageCount+tr(" Seiten · Zoom "," pages · Zoom ")+Math.round(zoom*100)+" %");}
    private void setZoom(float z){zoom=Math.max(MIN_ZOOM,Math.min(3.5f,z));zoomOut.setEnabled(zoom>MIN_ZOOM);score.requestLayout();score.invalidate();updateCoverage();if(zoom==MIN_ZOOM)horizontal.scrollTo(0,0);}
    private void menu(){
        iconMenu(tr("Menü","Menu"),
            new String[]{tr("Hilfe","Help"),tr("Einstellungen","Settings"),
                tr("Kontakt","Contact"),tr("Impressum","Legal notice")},
            new int[]{R.drawable.ic_menu_help,R.drawable.ic_menu_settings,
                R.drawable.ic_menu_contact,R.drawable.ic_menu_info},
            new Runnable[]{this::help,this::settings,this::contact,this::imprint});
    }

    private void settings(){
        iconMenu(tr("Einstellungen","Settings"),
            new String[]{
                tr("Erkennungsmodus: ","Detection mode: ")+(pairMode?tr("Klavier / zwei Systeme","Piano / paired staves"):tr("Einzelne Notenzeilen","Individual staves")),
                tr("PDF-Qualität: ","PDF quality: ")+(vectorMode?tr("Original (Vektor)","Original (vector)"):tr("Raster / sichtbare Ausschnitte","Raster / visible sections")),
                tr("Besetzungsvorlagen","Instrumentation presets"),
                tr("Seitenübersicht","Go to page"),tr("Zoom zurücksetzen","Reset zoom")},
            new int[]{R.drawable.ic_menu_detect,R.drawable.ic_menu_pdf,R.drawable.ic_menu_presets,
                R.drawable.ic_menu_pages,R.drawable.ic_menu_zoom},
            new Runnable[]{this::chooseDetection,this::chooseQuality,this::presets,this::jump,
                ()->{if(project!=null)setZoom(MIN_ZOOM);}});
    }

    private void iconMenu(String title,String[] choices,int[] icons,Runnable[] actions){
        AlertDialog.Builder builder=new AlertDialog.Builder(this).setTitle(title);
        ArrayAdapter<String> adapter=new ArrayAdapter<String>(builder.getContext(),android.R.layout.simple_list_item_1,choices){
            @Override public View getView(int position,View convertView,ViewGroup parent){
                TextView label=(TextView)super.getView(position,convertView,parent);
                android.graphics.drawable.Drawable icon=label.getContext().getDrawable(icons[position]).mutate();
                icon.setTintList(label.getTextColors());
                icon.setBounds(0,0,dp(24),dp(24));
                label.setCompoundDrawablesRelative(icon,null,null,null);
                label.setCompoundDrawablePadding(dp(16));
                return label;
            }
        };
        builder.setAdapter(adapter,(d,w)->actions[w].run()).show();
    }

    private void contact(){
        Uri email=Uri.parse("mailto:"+SUPPORT_EMAIL);
        try{startActivity(new Intent(Intent.ACTION_SENDTO,email));}
        catch(ActivityNotFoundException e){
            toast(tr("Keine E-Mail-App verfügbar","No email app available")+": "+SUPPORT_EMAIL);
        }
    }

    private void imprint(){
        android.text.SpannableStringBuilder info=new android.text.SpannableStringBuilder("Manuel Pollhammer");
        int nameEnd=info.length();
        int flags=android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE;
        info.setSpan(new android.text.style.StyleSpan(Typeface.BOLD),0,nameEnd,flags);
        info.setSpan(new android.text.style.RelativeSizeSpan(1.08f),0,nameEnd,flags);
        info.append("\n \n");
        info.setSpan(new android.text.style.RelativeSizeSpan(.16f),nameEnd+1,info.length(),flags);
        info.append("Puch bei Hallein\nSalzburg\n\n");
        appendImprintIcon(info,R.drawable.ic_imprint_web);
        appendImprintLink(info,"www.pollhammer.org",()->openExternal("https://www.pollhammer.org"));
        appendImprintLinkGap(info);
        appendImprintIcon(info,R.drawable.ic_imprint_github);
        appendImprintLink(info,"PartiSplit",()->openExternal("https://github.com/pollhammer/PartiSplit"));
        appendImprintLinkGap(info);
        appendImprintIcon(info,R.drawable.ic_imprint_privacy);
        appendImprintLink(info,"Privacy policy",this::privacyPolicy);
        int linkEnd=info.length();
        info.append("\n \n");
        info.setSpan(new android.text.style.RelativeSizeSpan(.45f),linkEnd+1,info.length(),flags);
        info.append("v").append(BuildConfig.VERSION_NAME);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(tr("Impressum","Legal notice"))
            .setMessage(info).setPositiveButton(tr("Schließen","Close"),null).show();
        Button close=dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        info.setSpan(new android.text.style.ForegroundColorSpan(close.getCurrentTextColor()),0,nameEnd,flags);
        TextView message=dialog.findViewById(android.R.id.message);
        if(message!=null){
            message.setPadding(message.getPaddingLeft(),message.getPaddingTop()+dp(6),
                message.getPaddingRight(),message.getPaddingBottom());
            message.setText(info);
            message.setLinkTextColor(close.getTextColors());
            message.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
        }
    }

    private void privacyPolicy(){
        WebView policy=new WebView(this);
        policy.setBackgroundColor(0xfff2f5f5);
        policy.getSettings().setJavaScriptEnabled(false);
        policy.getSettings().setAllowFileAccess(false);
        policy.getSettings().setAllowContentAccess(false);
        policy.getSettings().setBlockNetworkLoads(true);
        policy.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView view,String url){
                if(url.equals(POLICY_ASSET+"#de")||url.equals(POLICY_ASSET+"#en"))return false;
                if(url.equals("mailto:"+SUPPORT_EMAIL))contact();
                else if("https".equals(Uri.parse(url).getScheme()))openExternal(url);
                return true;
            }
        });
        FrameLayout content=new FrameLayout(this);
        content.addView(policy,new FrameLayout.LayoutParams(-1,-1));
        AlertDialog dialog=new AlertDialog.Builder(this).setView(content)
            .setPositiveButton(tr("Schließen","Close"),null).create();
        dialog.setOnDismissListener(d->{content.removeView(policy);policy.destroy();});
        dialog.show();
        Window window=dialog.getWindow();
        if(window!=null)window.setLayout(-1, (int)(content.getResources().getDisplayMetrics().heightPixels*.85f));
        policy.loadUrl(POLICY_ASSET);
    }

    private void appendImprintLinkGap(android.text.SpannableStringBuilder info){
        int start=info.length();
        info.append("\n \n");
        info.setSpan(new android.text.style.RelativeSizeSpan(.25f),start+1,info.length(),
            android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private void appendImprintIcon(android.text.SpannableStringBuilder info,int resource){
        android.graphics.drawable.Drawable icon=getDrawable(resource).mutate();
        int size=dp(16);
        icon.setBounds(0,0,size,size);
        int start=info.length();
        info.append("\u00a0\u00a0");
        info.setSpan(new android.text.style.ImageSpan(icon,android.text.style.ImageSpan.ALIGN_BASELINE),
            start,start+1,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private void appendImprintLink(android.text.SpannableStringBuilder info,String label,Runnable open){
        int start=info.length();
        info.append(label);
        info.setSpan(new android.text.style.ClickableSpan(){
            @Override public void onClick(View widget){open.run();}
        },start,info.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }
    private void chooseDetection(){new AlertDialog.Builder(this).setTitle(tr("Notensysteme erkennen","Staff detection")).setSingleChoiceItems(new String[]{tr("Einzelne Notenzeilen (Chor, Orchester)","Individual staves (choir, orchestra)"),tr("Je zwei Notenzeilen zusammen (Klavier)","Group two staves (piano)")},pairMode?1:0,(d,w)->{pairMode=w==1;getPreferences(0).edit().putBoolean("pairs",pairMode).apply();d.dismiss();toast(tr("Modus gespeichert. Erkennen für bestehende Seiten erneut wählen.","Mode saved. Choose Detect again for existing pages."));}).setNegativeButton(tr("Schließen","Close"),null).show();}
    private void chooseQuality(){new AlertDialog.Builder(this).setTitle(tr("Exportqualität","Export quality")).setSingleChoiceItems(new String[]{tr("Originalqualität (Vektoren / eingebettete Bilder)","Original quality (vectors / embedded images)"),tr("Raster (nur sichtbare Notenausschnitte)","Raster (visible score sections only)")},vectorMode?0:1,(d,w)->{vectorMode=w==0;getPreferences(0).edit().putBoolean("vector",vectorMode).apply();d.dismiss();if(vectorMode)new AlertDialog.Builder(this).setTitle(tr("Hinweis zur Originalqualität","Original quality notice")).setMessage(tr("Vektor-PDFs verwenden Ausschnittmasken. Nicht sichtbare Inhalte der ursprünglichen Partitur können in der PDF technisch erhalten bleiben. Für vertrauliche Einzelstimmen den Rastermodus verwenden.","Vector PDFs use clipping masks. Hidden contents of the original score may remain embedded in the PDF. Use raster mode for confidential parts.")).setPositiveButton(tr("OK","OK"),null).show();}).setNegativeButton(tr("Schließen","Close"),null).show();}
    private void presets(){String raw=getPreferences(0).getString("presets","");ArrayList<String> entries=new ArrayList<>();for(String x:raw.split("\\n"))if(!x.trim().isEmpty())entries.add(x);entries.add(tr("Neue Besetzung speichern …","Save a new instrumentation …"));new AlertDialog.Builder(this).setTitle(tr("Besetzungsvorlagen","Instrumentation presets")).setItems(entries.toArray(new String[0]),(d,w)->{if(w==entries.size()-1){EditText e=new EditText(this);e.setHint(tr("Sopran, Alt, Tenor, Bass","Soprano, Alto, Tenor, Bass"));new AlertDialog.Builder(this).setTitle(tr("Neue Besetzung","New instrumentation")).setView(e).setPositiveButton(tr("Speichern","Save"),(q,k)->{String s=e.getText().toString().trim().replace('\n',',');if(!s.isEmpty())getPreferences(0).edit().putString("presets",raw.isEmpty()?s:raw+"\n"+s).apply();}).setNegativeButton(tr("Abbrechen","Cancel"),null).show();}else{String s=entries.get(w);new AlertDialog.Builder(this).setTitle(s).setItems(new String[]{tr("Als Stimmenfolge verwenden","Use as part sequence"),tr("Vorlage löschen","Delete preset")},(q,k)->{if(k==0){getPreferences(0).edit().putString("lastSequence",s).apply();if(project!=null)nameSequence();else toast(tr("Vorlage ausgewählt. Zuerst eine PDF öffnen.","Preset selected. Open a PDF first."));}else{entries.remove(w);entries.remove(entries.size()-1);getPreferences(0).edit().putString("presets",android.text.TextUtils.join("\n",entries)).apply();}}).show();}}).setNegativeButton(tr("Schließen","Close"),null).show();}

    private void changed(){save();score.invalidate();updateCoverage();}
    private void save(){if(project==null)return;try{JSONObject j=new JSONObject(), all=new JSONObject();j.put("title",title);j.put("page",pageIndex);for(Map.Entry<Integer,PageData> entry:pages.entrySet()){PageData p=entry.getValue();if(!p.initialized)continue;JSONObject x=new JSONObject();x.put("cuts",new JSONArray(p.cuts));x.put("names",new JSONArray(p.names));all.put(entry.getKey().toString(),x);}j.put("pages",all);writeJson(project,j);}catch(Exception e){error(e);}}
    private static void writeJson(File dir,JSONObject j)throws IOException {android.util.AtomicFile af=new android.util.AtomicFile(new File(dir,"layout.json"));FileOutputStream o=af.startWrite();try{o.write(j.toString().getBytes("UTF-8"));af.finishWrite(o);}catch(IOException e){af.failWrite(o);throw e;}}
    private static String readText(File f)throws IOException {android.util.AtomicFile af=new android.util.AtomicFile(f);return new String(af.readFully(),"UTF-8");}
    private void rename(){if(selected<0){toast(tr("Zuerst einen Abschnitt antippen","Tap a section first"));return;}final int index=selected;PageData p=current();EditText input=new EditText(this);input.setSingleLine(true);input.setText(p.names.get(index));input.setHint(tr("z. B. Klarinette 1, all, skip","e.g. Clarinet 1, all, skip"));new AlertDialog.Builder(this).setTitle(tr("Abschnitt benennen","Name section")).setView(input).setPositiveButton(tr("Speichern","Save"),(d,w)->{p.names.set(index,input.getText().toString().trim());changed();}).setNegativeButton(tr("Abbrechen","Cancel"),null).show();}
    private void removeLine(){PageData p=current();if(selected<0||p.cuts.isEmpty()){toast(tr("Abschnitt neben der zu löschenden Linie antippen","Tap a section next to the line to delete"));return;}int idx=Math.min(selected,p.cuts.size()-1);new AlertDialog.Builder(this).setTitle(tr("Trennlinie löschen?","Delete separator?")).setMessage(tr("Der ausgewählte Abschnitt wird mit seinem Nachbarn verbunden.","The selected section will be merged with its neighbour.")).setPositiveButton(tr("Löschen","Delete"),(d,w)->{p.remove(idx);selected=Math.min(selected,p.names.size()-1);changed();}).setNegativeButton(tr("Abbrechen","Cancel"),null).show();}
    private void nameSequence(){EditText input=new EditText(this);input.setHint(tr("Flöte, Oboe, Klarinette, Fagott","Flute, Oboe, Clarinet, Bassoon"));input.setText(getPreferences(0).getString("lastSequence",""));input.setSingleLine(false);new AlertDialog.Builder(this).setTitle(tr("Wiederkehrende Stimmenfolge","Recurring part sequence")).setMessage(tr("Instrumente mit Komma trennen. Die Reihenfolge beginnt auf jeder Seite neu. Bereits benannte Abschnitte bleiben erhalten; 'all' und 'skip' zählen nicht mit.","Separate instrument names with commas. The sequence starts again on each page. Existing names are kept; 'all' and 'skip' are not counted.")).setView(input).setPositiveButton(tr("Alle Seiten","All pages"),(d,w)->{List<String> seq=new ArrayList<>();for(String s:input.getText().toString().split("[,;\\n]"))if(!s.trim().isEmpty())seq.add(s.trim());if(seq.isEmpty()){toast(tr("Keine Namen eingegeben","No names entered"));return;}getPreferences(0).edit().putString("lastSequence",android.text.TextUtils.join(", ",seq)).apply();File dir=project;runTask(tr("Seiten werden erkannt und benannt …","Detecting and naming pages …"),()->{TreeMap<Integer,PageData> result=copyPages();try(PdfRenderer r=renderer(dir)){for(int i=0;i<r.getPageCount();i++){PageData p=result.get(i);if(p==null){p=new PageData();try(PdfRenderer.Page pg=r.openPage(i)){Bitmap b=renderPage(pg,1200);try{p.reset(detect(b));}finally{b.recycle();}}result.put(i,p);}int pos=0;for(int k=0;k<p.names.size();k++){String old=p.names.get(k);if(common(old)||skip(old))continue;if(old.isEmpty())p.names.set(k,seq.get(pos%seq.size()));pos++;}progress(i+1,r.getPageCount(),tr("Seite ","Page ")+(i+1)+" / "+r.getPageCount());}}return result;},result->{pages.clear();pages.putAll(result);changed();toast(tr("Stimmenfolge zugewiesen – bitte kontrollieren","Part sequence assigned – please review"));});}).setNegativeButton(tr("Abbrechen","Cancel"),null).show();}
    private TreeMap<Integer,PageData> copyPages(){TreeMap<Integer,PageData> result=new TreeMap<>();for(Map.Entry<Integer,PageData> e:pages.entrySet()){PageData p=new PageData();p.cuts.addAll(e.getValue().cuts);p.names.clear();p.names.addAll(e.getValue().names);p.initialized=e.getValue().initialized;result.put(e.getKey(),p);}return result;}
    private static boolean common(String n){return "all".equalsIgnoreCase(n)||"alle".equalsIgnoreCase(n);}
    private static boolean skip(String n){return "skip".equalsIgnoreCase(n)||"auslassen".equalsIgnoreCase(n);}
    private LinkedHashSet<String> parts(){LinkedHashSet<String> s=new LinkedHashSet<>();for(PageData p:pages.values())for(String n:p.names)if(!n.isEmpty()&&!common(n)&&!skip(n))s.add(n);return s;}
    private boolean checkLabels(){if(parts().isEmpty()){toast(tr("Zuerst mindestens eine Stimme benennen","Name at least one part first"));return false;}return true;}
    private void choosePreview(){if(!checkLabels())return;String[] names=parts().toArray(new String[0]);new AlertDialog.Builder(this).setTitle(tr("Stimme für die Vorschau","Select part to preview")).setItems(names,(d,w)->{String n=names[w];File dir=project;TreeMap<Integer,PageData> data=copyPages();runTask(tr("Vorschau wird erstellt …","Creating preview …"),()->{File f=new File(getCacheDir(),"preview.pdf");progressBase=0;progressTotal=Math.max(1,data.size());try(OutputStream out=new FileOutputStream(f)){createPart(dir,data,n,out);}return f;},f->showPreview(f,n,0));}).show();}
    private void showPreview(File f,String name,int index){
        try{
            final int count;
            try(PdfRenderer r=new PdfRenderer(ParcelFileDescriptor.open(f,ParcelFileDescriptor.MODE_READ_ONLY))){count=r.getPageCount();}
            final int[] page={index};
            PreviewView image=new PreviewView();
            LinearLayout content=new LinearLayout(this);content.setOrientation(1);
            TextView guidance=text(tr("Wischen zum Blättern · Zwei Finger zum Zoomen","Swipe to turn pages · Pinch to zoom"),11);
            guidance.setGravity(Gravity.CENTER);guidance.setPadding(dp(6),0,dp(6),dp(4));content.addView(guidance);
            int height=Math.max(dp(180),(int)(getResources().getDisplayMetrics().heightPixels*.63f));
            content.addView(image,new LinearLayout.LayoutParams(-1,height));
            AlertDialog dialog=new AlertDialog.Builder(this).setTitle(name+" · "+(index+1)+" / "+count).setView(content).setNegativeButton(tr("Schließen","Close"),null).setNeutralButton(tr("‹ Seite","‹ Page"),null).setPositiveButton(tr("Seite ›","Page ›"),null).create();
            LoadPage loadPage=target->{
                if(target<0||target>=count)return;
                try{Bitmap bitmap=renderPreviewPage(f,target);image.setPage(bitmap);page[0]=target;dialog.setTitle(name+" · "+(target+1)+" / "+count);
                    dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(target>0);
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(target+1<count);
                }catch(Exception e){error(e);}
            };
            image.onTurn=delta->loadPage.load(page[0]+delta);
            dialog.setOnShowListener(d->{dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->loadPage.load(page[0]-1));dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->loadPage.load(page[0]+1));loadPage.load(index);});
            dialog.setOnDismissListener(d->image.release());
            dialog.show();
        }catch(Exception e){error(e);}
    }
    private Bitmap renderPreviewPage(File f,int index)throws IOException{
        try(PdfRenderer r=new PdfRenderer(ParcelFileDescriptor.open(f,ParcelFileDescriptor.MODE_READ_ONLY));PdfRenderer.Page pg=r.openPage(index)){return renderPage(pg,2000);}
    }
    private interface LoadPage {void load(int page);}
    private interface TurnPage {void turn(int delta);}
    private class PreviewView extends View{
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        private final ScaleGestureDetector pinch;
        private Bitmap bitmap;private float zoomFactor=1f,offsetX=0,offsetY=0,lastX,lastY,startX,startY;
        private boolean multi=false,startedZoomed=false;
        TurnPage onTurn;
        PreviewView(){super(MainActivity.this);setBackgroundColor(Color.WHITE);
            pinch=new ScaleGestureDetector(MainActivity.this,new ScaleGestureDetector.SimpleOnScaleGestureListener(){
                @Override public boolean onScaleBegin(ScaleGestureDetector d){multi=true;return true;}
                @Override public boolean onScale(ScaleGestureDetector d){float before=zoomFactor;zoomFactor=Math.max(1f,Math.min(5f,before*d.getScaleFactor()));float ratio=zoomFactor/before;
                    float fx=d.getFocusX()-getWidth()/2f,fy=d.getFocusY()-getHeight()/2f;
                    offsetX=fx-(fx-offsetX)*ratio;offsetY=fy-(fy-offsetY)*ratio;clamp();invalidate();return true;}
            });pinch.setQuickScaleEnabled(false);
        }
        void setPage(Bitmap b){release();bitmap=b;zoomFactor=1f;offsetX=offsetY=0;invalidate();}
        void release(){if(bitmap!=null){bitmap.recycle();bitmap=null;}invalidate();}
        private float fit(){return bitmap==null?1:Math.min(getWidth()/(float)bitmap.getWidth(),getHeight()/(float)bitmap.getHeight());}
        private void clamp(){if(bitmap==null)return;float scale=fit()*zoomFactor;float maxX=Math.max(0,(bitmap.getWidth()*scale-getWidth())/2f),maxY=Math.max(0,(bitmap.getHeight()*scale-getHeight())/2f);
            offsetX=Math.max(-maxX,Math.min(maxX,offsetX));offsetY=Math.max(-maxY,Math.min(maxY,offsetY));}
        @Override protected void onSizeChanged(int w,int h,int ow,int oh){clamp();}
        @Override protected void onDraw(Canvas c){super.onDraw(c);if(bitmap==null)return;float scale=fit()*zoomFactor,w=bitmap.getWidth()*scale,h=bitmap.getHeight()*scale;
            float x=(getWidth()-w)/2f+offsetX,y=(getHeight()-h)/2f+offsetY;c.drawBitmap(bitmap,null,new RectF(x,y,x+w,y+h),paint);}
        @Override public boolean onTouchEvent(MotionEvent e){if(bitmap==null)return false;pinch.onTouchEvent(e);switch(e.getActionMasked()){
            case MotionEvent.ACTION_DOWN:multi=false;startedZoomed=zoomFactor>1.01f;startX=lastX=e.getX();startY=lastY=e.getY();getParent().requestDisallowInterceptTouchEvent(true);return true;
            case MotionEvent.ACTION_POINTER_DOWN:multi=true;return true;
            case MotionEvent.ACTION_POINTER_UP:multi=true;return true;
            case MotionEvent.ACTION_MOVE:if(!multi&&!pinch.isInProgress()&&zoomFactor>1.01f){offsetX+=e.getX()-lastX;offsetY+=e.getY()-lastY;clamp();invalidate();}lastX=e.getX();lastY=e.getY();return true;
            case MotionEvent.ACTION_UP:getParent().requestDisallowInterceptTouchEvent(false);float dx=e.getX()-startX,dy=e.getY()-startY;
                if(!multi&&!startedZoomed&&zoomFactor<=1.01f&&Math.abs(dx)>dp(48)&&Math.abs(dx)>Math.abs(dy)*1.5f&&onTurn!=null)onTurn.turn(dx<0?1:-1);
                else if(!multi&&Math.abs(dx)<dp(8)&&Math.abs(dy)<dp(8))performClick();return true;
            case MotionEvent.ACTION_CANCEL:getParent().requestDisallowInterceptTouchEvent(false);return true;
            default:return true;
        }}
        @Override public boolean performClick(){super.performClick();return true;}
    }
    private void export(Uri tree){final File dir=project;final TreeMap<Integer,PageData> data=copyPages();final List<String> names=new ArrayList<>(pendingExportParts);pendingExportParts.clear();pendingExportProject="";final String base=title.replaceFirst("(?i)\\.pdf$","");runTask(tr("Einzelstimmen werden erzeugt …","Creating individual parts …"),()->{Uri folder=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));int count=0;for(String n:names){progressBase=count*data.size();progressTotal=Math.max(1,names.size()*data.size());File tmp=File.createTempFile("part-",".pdf",getCacheDir());try{try(OutputStream out=new FileOutputStream(tmp)){createPart(dir,data,n,out);}String filename=safe(base)+" - "+safe(n)+".pdf";Uri item=DocumentsContract.createDocument(getContentResolver(),folder,"application/pdf",filename);if(item==null)throw new IOException(tr("Datei kann nicht angelegt werden: ","Cannot create file: ")+filename);try(InputStream in=new FileInputStream(tmp);OutputStream out=getContentResolver().openOutputStream(item)){if(out==null)throw new IOException(tr("Ziel nicht beschreibbar","Destination is not writable"));byte[] buf=new byte[65536];int len;while((len=in.read(buf))!=-1)out.write(buf,0,len);}count++;progress(count*data.size(),Math.max(1,names.size()*data.size()),tr("Stimme ","Part ")+count+" / "+names.size());}finally{tmp.delete();}}return count;},count->new AlertDialog.Builder(this).setTitle(tr("Export abgeschlossen","Export complete")).setMessage(count+tr(" PDF-Einzelstimmen gespeichert. Nicht benannte Abschnitte wurden ausgelassen."," PDF parts saved. Unnamed sections were omitted.")).setPositiveButton(tr("OK","OK"),null).show());}
    private String safe(String n){String s=n.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]","_").trim();if(s.isEmpty())s=tr("Stimme","Part");return s.substring(0,Math.min(65,s.length()));}
    private void createPart(File dir,TreeMap<Integer,PageData> data,String name,OutputStream out)throws Exception {
        if(vectorMode){createVectorPart(dir,data,name,out);return;}
        int done=0;
        PdfDocument doc=new PdfDocument();
        PdfDocument.Page output=null;
        try(PdfRenderer r=new PdfRenderer(ParcelFileDescriptor.open(new File(dir,"score.pdf"),ParcelFileDescriptor.MODE_READ_ONLY))){
            int num=0;float y=0;Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);paint.setColor(Color.BLACK);
            for(Map.Entry<Integer,PageData> en:data.entrySet()){progress(progressBase+(++done),progressTotal,tr("Stimme ","Part ")+name+tr(" · Seite "," · Page ")+(en.getKey()+1));PageData p=en.getValue();boolean useful=false;for(String n:p.names)if(name.equals(n)||common(n))useful=true;if(!useful)continue;
                try(PdfRenderer.Page input=r.openPage(en.getKey())){Bitmap b=renderPage(input,2400);try{float scale=535f/b.getWidth();for(int k=0;k<p.names.size();k++){String n=p.names.get(k);if(!name.equals(n)&&!common(n))continue;int top=Math.max(0,Math.round(p.top(k)*b.getHeight())),bottom=Math.min(b.getHeight(),Math.round(p.bottom(k)*b.getHeight()));if(bottom<=top)continue;float localScale=Math.min(scale,752f/(bottom-top));float height=(bottom-top)*localScale;
                    if(output!=null&&y+height>805){doc.finishPage(output);output=null;}
                    if(output==null){output=doc.startPage(new PdfDocument.PageInfo.Builder(595,842,++num).create());Canvas c=output.getCanvas();paint.setTextSize(13);c.drawText(name,30,27,paint);paint.setTextSize(9);c.drawText(""+num,550,27,paint);y=43;}
                    float drawnWidth=b.getWidth()*localScale;float x=(595-drawnWidth)/2;
                    output.getCanvas().drawBitmap(b,new Rect(0,top,b.getWidth(),bottom),new RectF(x,y,x+drawnWidth,y+height),paint);y+=height+9;
                }}finally{b.recycle();}}
            }if(output!=null){doc.finishPage(output);output=null;}if(num==0)throw new IOException(tr("Keine Abschnitte für ","No sections for ")+name);doc.writeTo(out);
        }finally{if(output!=null)doc.finishPage(output);doc.close();}
    }
        private void createVectorPart(File dir,TreeMap<Integer,PageData> data,String name,OutputStream out)throws Exception{
        try(com.tom_roush.pdfbox.pdmodel.PDDocument src=com.tom_roush.pdfbox.pdmodel.PDDocument.load(new File(dir,"score.pdf"),com.tom_roush.pdfbox.io.MemoryUsageSetting.setupTempFileOnly());
            com.tom_roush.pdfbox.pdmodel.PDDocument dst=new com.tom_roush.pdfbox.pdmodel.PDDocument(com.tom_roush.pdfbox.io.MemoryUsageSetting.setupTempFileOnly())){
            com.tom_roush.pdfbox.multipdf.PDFCloneUtility cloner=new com.tom_roush.pdfbox.multipdf.PDFCloneUtility(dst);
            com.tom_roush.pdfbox.pdmodel.PDPageContentStream stream=null;float cursor=0;int done=0;
            try{
                for(Map.Entry<Integer,PageData> entry:data.entrySet()){
                    progress(progressBase+(++done),progressTotal,tr("Stimme ","Part ")+name+tr(" · Seite "," · Page ")+(entry.getKey()+1));
                    PageData p=entry.getValue();boolean useful=false;for(String n:p.names)if(name.equals(n)||common(n))useful=true;if(!useful)continue;
                    com.tom_roush.pdfbox.pdmodel.PDPage original=src.getPage(entry.getKey());
                    com.tom_roush.pdfbox.pdmodel.common.PDRectangle box=original.getCropBox();
                    float x0=box.getLowerLeftX(),y0=box.getLowerLeftY(),w=box.getWidth(),h=box.getHeight();
                    int rot=((original.getRotation()%360)+360)%360;
                    float sw=(rot==90||rot==270)?h:w,sh=(rot==90||rot==270)?w:h;
                    if(sw<=0||sh<=0)throw new IOException(tr("Ungültiges PDF-Seitenformat","Invalid PDF page format"));
                    com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject form=new com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject(dst);
                    form.setBBox(box);
                    if(original.getResources()!=null)form.setResources(new com.tom_roush.pdfbox.pdmodel.PDResources((com.tom_roush.pdfbox.cos.COSDictionary)cloner.cloneForNewDocument(original.getResources().getCOSObject())));
                    try(InputStream in=original.getContents();OutputStream fo=form.getCOSObject().createOutputStream(com.tom_roush.pdfbox.cos.COSName.FLATE_DECODE)){byte[] buf=new byte[32768];int n;while((n=in.read(buf))!=-1)fo.write(buf,0,n);}
                    for(int i=0;i<p.names.size();i++){String n=p.names.get(i);if(!name.equals(n)&&!common(n))continue;
                        float top=p.top(i)*sh,bot=p.bottom(i)*sh,seg=bot-top;
                        float scale=Math.min(535f/sw,750f/Math.max(1,seg)),height=seg*scale;
                        if(stream==null||cursor-height<30){if(stream!=null)stream.close();com.tom_roush.pdfbox.pdmodel.PDPage page=new com.tom_roush.pdfbox.pdmodel.PDPage(com.tom_roush.pdfbox.pdmodel.common.PDRectangle.A4);dst.addPage(page);stream=new com.tom_roush.pdfbox.pdmodel.PDPageContentStream(dst,page);cursor=800;
                            stream.beginText();stream.setFont(com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA,10);stream.newLineAtOffset(30,817);stream.showText(name.replaceAll("[^\\x20-\\x7E]","?"));stream.endText();}
                        float left=(595-sw*scale)/2,bottom=cursor-height;
                        stream.saveGraphicsState();stream.addRect(left,bottom,sw*scale,height);stream.clip();
                        float tx=left,ty=bottom-(sh-bot)*scale;
                        stream.transform(new com.tom_roush.pdfbox.util.Matrix(scale,0,0,scale,tx,ty));
                        com.tom_roush.pdfbox.util.Matrix orient;
                        if(rot==90)orient=new com.tom_roush.pdfbox.util.Matrix(0,-1,1,0,-y0,w+x0);
                        else if(rot==180)orient=new com.tom_roush.pdfbox.util.Matrix(-1,0,0,-1,w+x0,h+y0);
                        else if(rot==270)orient=new com.tom_roush.pdfbox.util.Matrix(0,1,-1,0,h+y0,-x0);
                        else orient=new com.tom_roush.pdfbox.util.Matrix(1,0,0,1,-x0,-y0);
                        stream.transform(orient);stream.drawForm(form);stream.restoreGraphicsState();cursor=bottom-7;
                    }
                }
            }finally{if(stream!=null)stream.close();}
            if(dst.getNumberOfPages()==0)throw new IOException(tr("Keine Abschnitte für ","No sections for ")+name);dst.save(out);
        }
    }
    private interface Job<T>{T run()throws Exception;}private interface Done<T>{void accept(T result);}
    private <T>void runTask(String message,Job<T> job,Done<T> done){if(busy)return;busy=true;ProgressDialog progress=new ProgressDialog(this);progress.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);progress.setMax(100);progress.setIndeterminate(true);progress.setMessage(message);progress.setCancelable(false);activeProgress=progress;progress.show();worker.execute(()->{try{T v=job.run();runOnUiThread(()->{busy=false;activeProgress=null;progress.dismiss();if(!isFinishing())done.accept(v);});}catch(Exception e){runOnUiThread(()->{busy=false;activeProgress=null;progress.dismiss();if(!isFinishing())error(e);});}});}
    private void progress(int completed,int total,String msg){final int value=Math.min(100,Math.max(0,Math.round(completed*100f/Math.max(1,total))));runOnUiThread(()->{if(activeProgress!=null){activeProgress.setIndeterminate(false);activeProgress.setProgress(value);activeProgress.setMessage(msg);}});}

    private void openExternal(String url){try{Intent i=new Intent(Intent.ACTION_VIEW,Uri.parse(url));i.addCategory(Intent.CATEGORY_BROWSABLE);startActivity(i);}catch(ActivityNotFoundException e){toast(tr("Kein Browser verfügbar","No browser available"));}}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    private void error(Exception e){new AlertDialog.Builder(this).setTitle(tr("Fehler","Error")).setMessage(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage()).setPositiveButton(tr("OK","OK"),null).show();}
    private class ScoreView extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);private int drag=-1;private float downX,downY;private long lastTap=0;private int lastSegment=-1;
        ScoreView(){super(MainActivity.this);setBackgroundColor(Color.WHITE);}
        @Override protected void onMeasure(int ws,int hs){int base=horizontal!=null&&horizontal.getWidth()>0?horizontal.getWidth():getResources().getDisplayMetrics().widthPixels-dp(16);int w=Math.max(1,Math.round(base*zoom));int h=preview==null?dp(200):Math.round(w*(float)preview.getHeight()/preview.getWidth());setMeasuredDimension(w,h);}
        @Override protected void onDraw(Canvas c){super.onDraw(c);if(preview==null)return;float w=getWidth(),h=getHeight();p.setColor(Color.WHITE);c.drawBitmap(preview,null,new RectF(0,0,w,h),p);PageData d=current();for(int i=0;i<d.names.size();i++){float a=d.top(i)*h,b=d.bottom(i)*h;if(i==selected){p.setColor(0x3027aa98);c.drawRect(0,a,w,b,p);}String n=d.names.get(i);if(!n.isEmpty()){p.setTextSize(dp(10));float box=Math.min(w,p.measureText(n)+dp(10));p.setColor(0xc4176c65);c.drawRect(0,a,box,Math.min(b,a+dp(17)),p);p.setColor(Color.WHITE);c.save();c.clipRect(0,a,box,b);c.drawText(n,dp(6),a+dp(12),p);c.restore();}}
            p.setStrokeWidth(dp(1.3f));for(float line:d.cuts){float y=line*h;p.setColor(0xffd74743);c.drawLine(0,y,w,y,p);c.drawCircle(w-dp(10),y,dp(5),p);}}
        @Override public boolean onTouchEvent(android.view.MotionEvent e){if(preview==null||busy)return false;float y=Math.max(0,Math.min(.99999f,e.getY()/getHeight()));PageData d=current();switch(e.getActionMasked()){
            case MotionEvent.ACTION_DOWN:downX=e.getX();downY=e.getY();drag=-1;if(!addMode){float best=dp(8);for(int i=0;i<d.cuts.size();i++){float dist=Math.abs(e.getY()-d.cuts.get(i)*getHeight());if(dist<best){best=dist;drag=i;}}}if(drag>=0)getParent().requestDisallowInterceptTouchEvent(true);return true;
            case MotionEvent.ACTION_MOVE:if(drag>=0){float lo=drag==0?.008f:d.cuts.get(drag-1)+.008f,hi=drag==d.cuts.size()-1?.992f:d.cuts.get(drag+1)-.008f;d.cuts.set(drag,Math.max(lo,Math.min(hi,y)));invalidate();}return true;
            case MotionEvent.ACTION_UP:if(drag>=0){drag=-1;getParent().requestDisallowInterceptTouchEvent(false);changed();return true;}if(Math.abs(e.getX()-downX)>dp(12)||Math.abs(e.getY()-downY)>dp(12))return true;if(addMode){d.insert(y);addMode=false;refreshHint();selected=d.segment(y);changed();}else{selected=d.segment(y);invalidate();long now=SystemClock.uptimeMillis();if(lastSegment==selected&&now-lastTap<350){lastTap=0;rename();}else{lastTap=now;lastSegment=selected;}}performClick();return true;
            case MotionEvent.ACTION_CANCEL:if(drag>=0){drag=-1;changed();}getParent().requestDisallowInterceptTouchEvent(false);return true;
            default:return true;
        }}
        @Override public boolean performClick(){super.performClick();return true;}
    }
}
