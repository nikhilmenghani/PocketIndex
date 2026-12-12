"""PocketIndex companion. Select documents locally and send only encrypted bytes."""
import os, struct, secrets, hashlib, socket, threading, time
from pathlib import Path
from http.server import BaseHTTPRequestHandler, HTTPServer
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

ROOT = Path(__file__).resolve().parents[3]
GROUPS = ('Identity', 'Work', 'Travel', 'Banking', 'Cards', 'Accounts', 'Other')
TYPES = {'.jpg','.jpeg','.png','.webp','.pdf','.docx','.xlsx','.doc','.xls','.heic','.txt'}
MAX = 24 * 1024**2

def allowed(p):
    return (p.is_file() and not p.is_symlink() and p.suffix.lower() in TYPES
            and not any(x.lower().startswith(('.', 'credentials','1password')) for x in p.parts)
            and 0 < p.stat().st_size <= MAX)

def catalog():
    for folder in ('PersonalBackup','CorporateBackup'):
        base = ROOT / folder
        for directory, dirs, names in os.walk(base):
            dirs[:] = [s for s in dirs if not s.lower().startswith(('.', 'credentials','1password','books'))]
            for name in names:
                path = Path(directory)/name
                if allowed(path):
                    yield path

def field(s):
    data=s.encode()
    return struct.pack('>H',len(data))+data

def pack(paths, password, group, notes=''):
    if len(password)<16 or not password.isascii() or group not in GROUPS:
        raise ValueError('Use at least 16 ASCII characters for the transfer passphrase.')
    if not 1<=len(paths)<=500 or sum(p.stat().st_size for p in paths)>160*1024**2:
        raise ValueError('Choose 1–500 files, up to 160 MB total.')
    salt=secrets.token_bytes(16)
    key=hashlib.pbkdf2_hmac('sha256',password.encode(),salt,600000,32)
    aes=AESGCM(key)
    result=bytearray(b'PIX1'+salt+struct.pack('>I',len(paths)))
    for i,p in enumerate(paths):
        if not allowed(p):
            raise ValueError('Unsupported, restricted or over 24 MB: '+p.name)
        label=str(p.relative_to(ROOT).parent) if p.is_relative_to(ROOT) else ''
        data=field(p.name)+field(group)+field((notes+'\n'+label).strip())+p.read_bytes()
        iv=secrets.token_bytes(12)
        enc=iv+aes.encrypt(iv,data,f'PIX1:{len(paths)}:{i}'.encode())
        result.extend(struct.pack('>I',len(enc))+enc)
    return bytes(result)

def serve(payload,host):
    route='/'+secrets.token_urlsafe(24)+'/PocketIndex.pidx'
    class Handler(BaseHTTPRequestHandler):
        def log_message(self,*args): pass
        def do_GET(self):
            if self.path!=route:
                self.send_error(404)
                return
            self.send_response(200)
            self.send_header('Content-Type','application/octet-stream')
            self.send_header('Content-Disposition','attachment; filename="PocketIndex.pidx"')
            self.send_header('Content-Length',str(len(payload)))
            self.send_header('Cache-Control','no-store')
            self.end_headers()
            try: self.wfile.write(payload)
            except OSError: return
            self.server.done=True
    class Server(HTTPServer):
        def get_request(self):
            conn,addr=super().get_request()
            conn.settimeout(12)
            return conn,addr
    server=Server((host,0),Handler)
    server.timeout=.4
    server.done=False
    def run():
        end=time.monotonic()+300
        with server:
            while not server.done and time.monotonic()<end:
                server.handle_request()
        server.done=True
    threading.Thread(target=run,daemon=True).start()
    return server,f'http://{host}:{server.server_port}{route}'

def main():
    import tkinter as tk
    from tkinter import ttk, messagebox, filedialog
    from ipaddress import ip_address
    win=tk.Tk()
    win.title('PocketIndex  |  Private transfer')
    win.geometry('850x660')
    panel=ttk.Frame(win,padding=20)
    panel.pack(fill='both',expand=True)
    ttk.Label(panel,text='Send documents to PocketIndex',font=('Segoe UI',18,'bold')).pack(anchor='w')
    ttk.Label(panel,text='Select files for one person and category. Review the selection before exporting.').pack(anchor='w',pady=5)
    search=tk.StringVar()
    files=sorted(catalog(),key=lambda p:str(p).lower())
    visible=[]
    bar=ttk.Frame(panel);bar.pack(fill='x',pady=6)
    ttk.Label(bar,text='Search paths').pack(side='left')
    ttk.Entry(bar,textvariable=search).pack(side='left',fill='x',expand=True,padx=8)
    def browse():
        paths=[Path(s) for s in filedialog.askopenfilenames() if allowed(Path(s))]
        if not paths:return
        files[:]=list(dict.fromkeys(paths+files))
        search.set('')
        for i in range(len(paths)): listing.selection_set(i)
    ttk.Button(bar,text='Browse…',command=browse).pack(side='right')
    listing=tk.Listbox(panel,selectmode='extended',exportselection=False,font=('Segoe UI',10))
    listing.pack(fill='both',expand=True)
    def refresh(*args):
        listing.delete(0,'end')
        visible[:]=[p for p in files if all(q in str(p).lower() for q in search.get().lower().split())]
        for p in visible: listing.insert('end',str(p.relative_to(ROOT) if p.is_relative_to(ROOT) else p))
    search.trace_add('write',refresh);refresh()
    ttk.Label(panel,text='Ctrl/Shift selects multiple files. Changing the search clears selection. 24 MB per file.').pack(anchor='w',pady=4)
    def line(label):
        row=ttk.Frame(panel);row.pack(fill='x',pady=3)
        ttk.Label(row,text=label,width=26).pack(side='left')
        return row
    category=ttk.Combobox(line('Category'),values=GROUPS,state='readonly');category.current(0);category.pack(side='left')
    notes=ttk.Entry(line('Reference or tags'));notes.pack(fill='x')
    password=ttk.Entry(line('Passphrase (16+ ASCII)'),show='*');password.pack(fill='x')
    repeat=ttk.Entry(line('Repeat passphrase'),show='*');repeat.pack(fill='x')
    addresses=[ip for ip in socket.gethostbyname_ex(socket.gethostname())[2] if ip_address(ip).is_private and not ip_address(ip).is_loopback and not ip_address(ip).is_link_local]
    interface=ttk.Combobox(line('Private Wi-Fi address'),values=addresses,state='readonly')
    if addresses:interface.current(0)
    interface.pack(side='left')
    status=tk.StringVar(value='USB is simplest. For a link, use trusted Wi-Fi and enter the passphrase only in PocketIndex.')
    link=tk.StringVar()
    servers=[]
    def stop():
        for s in servers:s.done=True
        servers.clear();link.set('')
    def monitor():
        if servers and servers[-1].done:
            stop();status.set('Link closed. Import the downloaded .pidx in PocketIndex.')
        win.after(700,monitor)
    def send(network):
        try:
            chosen=[visible[i] for i in listing.curselection()]
            if not chosen:raise ValueError('Select one or more documents.')
            if password.get()!=repeat.get():raise ValueError('Passphrases do not match.')
            if network and not interface.get():raise ValueError('Choose a private network address first.')
            if not messagebox.askokcancel('Confirm selection',f'{len(chosen)} file(s) · {category.get()}\n'+'\n'.join(p.name for p in chosen[:8])+('\n…' if len(chosen)>8 else '')+('\n\nHost encrypted download on this network for up to 5 minutes?' if network else '\n\nSave an encrypted transfer file?')):return
            data=pack(chosen,password.get(),category.get(),notes.get())
            stop()
            if network:
                server,url=serve(data,interface.get());servers.append(server);link.set(url)
                status.set('One download · expires in 5 minutes. Keep this window open. Never share the passphrase with the link.')
            else:
                dest=filedialog.asksaveasfilename(defaultextension='.pidx',initialfile='PocketIndex.pidx')
                if not dest:return
                with open(dest,'xb') as out:out.write(data)
                status.set('Transfer saved. Copy to the phone and choose Import → Encrypted PC bundle.')
            for e in (password,repeat,notes):e.delete(0,'end')
        except Exception as exc:messagebox.showerror('Could not export',str(exc))
    actions=ttk.Frame(panel);actions.pack(fill='x',pady=8)
    for label,fn in [('Save encrypted file',lambda:send(False)),('Host private link',lambda:send(True)),('Stop link',stop)]:
        ttk.Button(actions,text=label,command=fn).pack(side='left',padx=3)
    ttk.Entry(panel,textvariable=link,state='readonly').pack(fill='x')
    ttk.Label(panel,textvariable=status,wraplength=750).pack(anchor='w',pady=6)
    monitor();win.mainloop()

if __name__=='__main__':main()
