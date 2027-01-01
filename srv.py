import socket,threading
s=socket.socket();s.bind(('127.0.0.1',19969));s.listen()
body=b'1746018 x\r\n'*300000
while 1:
    c,_=s.accept();r=c.recv(100);print(r,flush=True);c.sendall(b'just#0001*jlink/song.txt!%d#'%len(body)+body);threading.Timer(20,c.close).start()
