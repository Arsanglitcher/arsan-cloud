Set WshShell = CreateObject("WScript.Shell")
Set fso = CreateObject("Scripting.FileSystemObject")
currentDir = fso.GetParentFolderName(WScript.ScriptFullName)

' Run Java server in background without console window (0 = hidden)
WshShell.CurrentDirectory = currentDir
WshShell.Run "javaw FreeChatServer.java", 0, False

' Wait 1 second for socket readiness then open Free Chat
WScript.Sleep 1000
WshShell.Run "Free_Chat.html"
