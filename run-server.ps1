$env:JAVA_HOME = "C:\Program Files\Java\jdk-26.0.1"
$env:Path = "$env:JAVA_HOME\bin;C:\ProgramData\apache-maven-3.9.16\bin;$env:Path"

mvn javafx:run "-Djavafx.mainClass=com.example.messenger.server.ServerGuiApp"
