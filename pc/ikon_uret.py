"""Telefon uygulamasının vektör simgelerinden PC sürümünün PNG simgelerini üretir (playwright + Pillow ister)."""
import os,re,xml.etree.ElementTree as E
from playwright.sync_api import sync_playwright as S
K=os.path.dirname(os.path.abspath(__file__));R=K+'/../app/src/main/res/';A='{http://schemas.android.com/apk/res/android}'
def renk(c):
    c=c.lstrip('#');return ('#'+c[2:],int(c[:2],16)/255) if len(c)==8 else ('#'+c,1)
def svg(n):
    r=E.parse(R+'drawable/ic_%s.xml'%n).getroot();s=''
    for p in r.iter('path'):
        a='d="%s"'%re.sub(r'\s+',' ',p.get(A+'pathData'));f=p.get(A+'fillColor');k=p.get(A+'strokeColor')
        a+=' fill="%s" fill-opacity="%s"'%renk(f) if f else ' fill="none"'
        if k:
            a+=' stroke="%s" stroke-opacity="%s"'%renk(k)+' stroke-width="%s"'%p.get(A+'strokeWidth')
            for q,w in(('strokeLineCap','stroke-linecap'),('strokeLineJoin','stroke-linejoin')):
                if p.get(A+q):a+=' %s="%s"'%(w,p.get(A+q))
        s+='<path %s/>'%a
    return '<svg xmlns="http://www.w3.org/2000/svg" width="96" height="96" viewBox="0 0 %s %s">%s</svg>'%(r.get(A+'viewportWidth'),r.get(A+'viewportHeight'),s)
L="folder c_new c_hidden c_sort search_file c_settings t_zip t_delete apps star meta_folder meta_file clock t_tools usb sdcard lan warning file file_image file_video file_audio file_archive file_doc file_pdf file_sheet file_text file_apk t_info c_hash c_panes t_rename t_copy c_clipboard t_move c_mark t_openwith t_star t_up t_refresh t_extract t_selectall m_search m_sort m_menu check tree_closed t_wifi ftp".split()
os.makedirs(K+'/ikon',exist_ok=True)
with S() as p:
    b=p.chromium.launch();g=b.new_page(viewport={'width':96,'height':96})
    for n in L:
        g.set_content('<body style="margin:0">'+svg(n));g.screenshot(path=K+'/ikon/%s.png'%n,omit_background=True)
    b.close()
from PIL import Image
i=Image.open(R+'mipmap-xxxhdpi/ic_launcher.png').convert('RGBA');i.resize((96,96),Image.LANCZOS).save(K+'/ikon/logo.png')
i.resize((256,256),Image.LANCZOS).save(K+'/gravity.ico',sizes=[(16,16),(24,24),(32,32),(48,48),(64,64)],bitmap_format='bmp')
