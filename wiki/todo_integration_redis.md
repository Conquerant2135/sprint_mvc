# Liste des trucs a faire pour integrer redis 

+ [x] comprendre comment marche le systeme de Redis par rapport rapport a une Http simple
+ [x] reprendre le projet et voir toutes les dependances a la session
+ [ ] faire un plan pour integrer ce truc (wip)

Le plan a faire : 

+ transferer la gestion des cles dans le web.xml vers un properties si on peut
+ ecrire une classe qui centralise la gestion de session avec les methodes : 
    + [ ] setSession : place une session en fonction du type
    + [ ] initializeSesion : initalize en premier
    + [ ] getSession : recupere
    + [ ] checkSessionExistence : validation
    + [ ] checkSessionRole : validation
+ sachant que Redis conserve les sessions comme ca : Map<String,String> il faut trouver un moyen pour
trouver quel est le type original de cet element pour pouvoir retrouver le truc facilement