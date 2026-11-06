"""New authored families: two training, two validation, two frozen test per intent/language.
Assistant-authored synthetic data; independent review is still pending.
"""
POS={
'en':{
'open_app':'let me use {app}|run the application named {app}|could I get into {app}|I’d like {app} on screen|would you get {app} running|switch over to the {app} app',
'open_setting':'navigate to the {setting} settings screen|let me adjust {setting} in settings|I’d like the settings panel for {setting}|where can I change {setting} settings|bring me the configuration page for {setting}|let me see the system options for {setting}',
'open_launcher_settings':'let me configure Blink|navigate to the launcher preferences|I’d like Blink’s configuration screen|where are the settings for this launcher|bring me to Blink’s preferences screen|let me see the options for the Blink launcher',
'call_contact':'connect a phone call to {contact}|ring the contact {contact}|I’d like to ring {contact}|could I make a phone call to {contact}|get {contact} on the phone|connect me by phone with {contact}',
'message_contact':'let me chat with {contact} through {messenger}|create a message for {contact} in {messenger}|I’d like to contact {contact} by message using {messenger}|could I start messaging {contact} through {messenger}|get a conversation with {contact} ready on {messenger}|bring up a message for {contact} in {messenger}',
'search_web':'do an internet lookup for {query}|let me find web pages about {query}|I’d like internet results about {query}|could I look for {query} on the internet|get me web search results about {query}|look on the internet for information about {query}',
'home':'let me return to the launcher home screen|navigate back to home|I’d like to see my home screen again|could I get back to the home screen|bring back the launcher home screen|take me back to my phone’s home screen',
'help':'explain the supported voice commands|let me see command instructions|I’d like instructions for using voice commands|could I see what commands Blink accepts|bring up the help for voice commands|tell me how to use the supported commands'},
'he':{
'open_app':'אני רוצה להשתמש ב{app}|הרץ את האפליקציה בשם {app}|אפשר להיכנס אל {app}|הייתי רוצה את {app} על המסך|תעביר אותי לאפליקציה {app}|תן לי לפתוח את היישום בשם {app}',
'open_setting':'נווט למסך ההגדרות של {setting}|תן לי לשנות {setting} דרך ההגדרות|הייתי רוצה את לוח ההגדרות של {setting}|איפה משנים הגדרות של {setting}|תעביר אותי לעמוד אפשרויות {setting}|תן לי לראות את הגדרות המערכת עבור {setting}',
'open_launcher_settings':'תן לי להגדיר את בלינק|נווט להעדפות של המשגר|הייתי רוצה את מסך ההגדרות של בלינק|איפה משנים את הגדרות המשגר הזה|תעביר אותי לעמוד ההעדפות של בלינק|תן לי לראות את האפשרויות של משגר בלינק',
'call_contact':'צור שיחת טלפון עם {contact}|צלצל לאיש הקשר {contact}|הייתי רוצה לצלצל ל{contact}|אפשר לבצע שיחת טלפון אל {contact}|תעלה את {contact} לשיחה בטלפון|תחבר אותי בטלפון אל {contact}',
'message_contact':'תן לי לשוחח עם {contact} דרך {messenger}|צור הודעה עבור {contact} ב{messenger}|הייתי רוצה לכתוב ל{contact} באמצעות {messenger}|אפשר להתחיל התכתבות עם {contact} דרך {messenger}|תכין שיחה עם {contact} ב{messenger}|תעלה הודעה עבור {contact} ב{messenger}',
'search_web':'בצע חיפוש באינטרנט בנושא {query}|תן לי למצוא דפי אינטרנט על {query}|הייתי רוצה תוצאות מהאינטרנט בנושא {query}|אפשר לחפש ברשת מידע על {query}|תביא לי תוצאות חיפוש באינטרנט על {query}|חפש ברשת מידע בנושא {query}',
'home':'תן לי לחזור למסך הבית של המשגר|נווט בחזרה לבית|הייתי רוצה לראות שוב את מסך הבית|אפשר להגיע בחזרה למסך הבית|תעלה בחזרה את מסך הבית של המשגר|קח אותי בחזרה למסך הבית בטלפון',
'help':'הסבר את הפקודות הקוליות הנתמכות|תן לי לראות הוראות לפקודות|הייתי רוצה הוראות לשימוש בפקודות קוליות|אפשר לראות אילו פקודות בלינק מקבל|תעלה את העזרה לפקודות קוליות|תגיד לי איך משתמשים בפקודות הנתמכות'},
'ru':{
'open_app':'дай мне открыть {app}|включи приложение под названием {app}|я бы хотел зайти в {app}|хочу увидеть {app} на экране|переключись на приложение {app}|дай воспользоваться приложением {app}',
'open_setting':'перейди на экран параметров {setting}|дай изменить {setting} через настройки|я бы хотел панель настроек {setting}|где можно изменить настройки {setting}|открой для меня страницу параметров {setting}|дай посмотреть системные настройки {setting}',
'open_launcher_settings':'дай настроить Blink|перейди к предпочтениям лаунчера|я бы хотел экран настроек Blink|где можно изменить параметры этого лаунчера|открой для меня страницу предпочтений Blink|дай посмотреть параметры лаунчера Blink',
'call_contact':'соедини телефонный звонок с {contact}|позвони контакту с именем {contact}|я бы хотел набрать {contact}|можно сделать телефонный звонок контакту {contact}|соедини меня по телефону с {contact}|дай позвонить контакту {contact}',
'message_contact':'дай пообщаться с {contact} через {messenger}|создай сообщение для {contact} в {messenger}|я бы хотел написать {contact} через {messenger}|можно начать переписку с {contact} в {messenger}|подготовь разговор с {contact} через {messenger}|дай отправить сообщение контакту {contact} в {messenger}',
'search_web':'выполни интернет поиск по теме {query}|дай найти веб страницы о {query}|я бы хотел результаты из интернета о {query}|можно поискать в сети информацию о {query}|получи результаты веб поиска о {query}|поищи в интернете сведения о {query}',
'home':'дай вернуться на домашний экран лаунчера|перейди обратно домой|я бы хотел снова увидеть домашний экран|можно попасть обратно на главный экран|верни домашний экран лаунчера|дай вернуться на домашний экран телефона',
'help':'объясни поддерживаемые голосовые команды|дай инструкции по командам|я бы хотел инструкции для голосовых команд|можно узнать какие команды принимает Blink|открой справку о голосовых командах|расскажи как пользоваться поддерживаемыми командами'},
'fr':{
'open_app':'laisse moi utiliser {app}|exécute l’application nommée {app}|je souhaite accéder à {app}|j’aimerais voir {app} à l’écran|bascule vers l’application {app}|fais apparaître l’application {app}',
'open_setting':'va sur l’écran des options de {setting}|laisse moi ajuster {setting} dans les réglages|je souhaite le panneau de réglages de {setting}|où peut on changer les réglages de {setting}|amène moi à la page de configuration de {setting}|fais apparaître les options système de {setting}',
'open_launcher_settings':'laisse moi configurer Blink|va aux préférences du lanceur|je souhaite l’écran de configuration de Blink|où peut on changer les options de ce lanceur|amène moi à la page des préférences de Blink|fais apparaître les options du lanceur Blink',
'call_contact':'établis un appel avec {contact}|fais sonner le contact {contact}|je souhaite téléphoner à {contact}|pourrais je passer un coup de fil à {contact}|mets moi en communication téléphonique avec {contact}|laisse moi appeler le contact {contact}',
'message_contact':'laisse moi discuter avec {contact} via {messenger}|crée un message pour {contact} dans {messenger}|je souhaite écrire à {contact} au moyen de {messenger}|pourrais je commencer une conversation avec {contact} sur {messenger}|prépare une discussion avec {contact} dans {messenger}|fais apparaître un message pour {contact} via {messenger}',
'search_web':'effectue une recherche internet au sujet de {query}|laisse moi trouver des pages web sur {query}|je souhaite des résultats internet au sujet de {query}|pourrais je chercher des informations en ligne sur {query}|obtiens des résultats du web à propos de {query}|recherche sur internet des informations à propos de {query}',
'home':'laisse moi revenir à l’accueil du lanceur|va de nouveau à l’accueil|je souhaite revoir mon écran d’accueil|pourrais je retourner à l’écran principal|ramène l’écran d’accueil du lanceur|fais réapparaître l’écran d’accueil du téléphone',
'help':'explique les commandes vocales prises en charge|laisse moi voir les instructions des commandes|je souhaite les instructions des commandes vocales|pourrais je voir quelles commandes Blink accepte|fais apparaître l’aide des commandes vocales|dis moi comment utiliser les commandes acceptées'},
'zh':{
'open_app':'让我使用{app}|运行名叫{app}的应用|我希望进入{app}|我想在屏幕上看到{app}|切换到{app}应用|把{app}这个应用调出来',
'open_setting':'转到{setting}的系统设置界面|让我在设置中调整{setting}|我希望查看{setting}的设置面板|在哪里可以更改{setting}设置|带我进入{setting}的配置页面|把{setting}的系统选项显示出来',
'open_launcher_settings':'让我配置Blink|转到启动器的偏好选项|我希望查看Blink的配置界面|在哪里可以更改这个启动器的设置|带我进入Blink的偏好页面|把Blink启动器的选项显示出来',
'call_contact':'接通与{contact}的电话|呼叫名叫{contact}的联系人|我希望拨通{contact}|可以向{contact}拨出电话吗|帮我接通{contact}的电话|让我拨打联系人{contact}的号码',
'message_contact':'让我通过{messenger}与{contact}聊天|在{messenger}中创建给{contact}的消息|我希望使用{messenger}给{contact}写消息|可以在{messenger}中开始和{contact}聊天吗|在{messenger}中准备与{contact}的对话|把通过{messenger}给{contact}的消息调出来',
'search_web':'执行关于{query}的网络搜索|让我找到有关{query}的网页|我希望查看关于{query}的网络结果|可以在线查找关于{query}的信息吗|获取有关{query}的网页搜索结果|在互联网上查询有关{query}的资料',
'home':'让我回到启动器主屏幕|重新转到手机桌面|我希望再次看到手机主屏幕|可以重新回到主屏幕吗|把启动器主屏幕恢复到屏幕上|把手机的桌面显示回来',
'help':'解释支持的语音命令|让我查看命令的使用说明|我希望查看语音命令的说明|可以告诉我Blink接受哪些命令吗|把语音命令的帮助调出来|说明这些支持的命令该怎么使用'}
}
# Negation and cancellation surround a whole command; queries containing the
# same words are positive controls in dataset.py. This trains scope, not bans.
WRAP={
'en':{
'negation':['do not carry out this request: {command}','please don’t do this: {command}','refrain from doing this: {command}','I don’t want this done: {command}','you must not act on this: {command}','avoid doing the following: {command}'],
'cancellation':['{command}, wait cancel that','{command}; no stop this request','{command}, forget it please','{command}; actually I changed my mind','{command}, never mind that request','{command}; stop, I’m cancelling it'],
'multi_action':['{command} and then {other}','first {command}, then {other}','{command}; also {other}','do both: {command} plus {other}','after you {command}, {other}','perform two tasks: {command}; {other}']},
'he':{
'negation':['אל תבצע את הבקשה הזאת: {command}','בבקשה לא לעשות את זה: {command}','הימנע מביצוע הבקשה: {command}','אני לא רוצה שתעשה את זה: {command}','אסור לך לבצע את זה: {command}','אל תפעל לפי ההוראה הזאת: {command}'],
'cancellation':['{command}, רגע בטל את זה','{command}; לא עצור את הבקשה','{command}, תשכח מזה בבקשה','{command}; בעצם שיניתי את דעתי','{command}, לא משנה תבטל','{command}; עצור אני מבטל את זה'],
'multi_action':['{command} ואז {other}','קודם {command} ואחר כך {other}','{command}; וגם {other}','תעשה את שניהם: {command} בנוסף {other}','אחרי שתבצע {command}, תבצע {other}','בצע שתי משימות: {command}; {other}']},
'ru':{
'negation':['не выполняй этот запрос: {command}','пожалуйста не делай этого: {command}','воздержись от выполнения: {command}','я не хочу чтобы это выполнялось: {command}','нельзя исполнять эту просьбу: {command}','не действуй по этой инструкции: {command}'],
'cancellation':['{command}, подожди отмени это','{command}; нет останови запрос','{command}, забудь пожалуйста','{command}; вообще я передумал','{command}, не надо отмена','{command}; стоп я отменяю просьбу'],
'multi_action':['{command} а затем {other}','сначала {command}, потом {other}','{command}; ещё {other}','сделай оба: {command} плюс {other}','после того как {command}, {other}','выполни две задачи: {command}; {other}']},
'fr':{
'negation':['n’exécute pas cette demande: {command}','ne fais pas ceci s’il te plaît: {command}','abstiens toi de faire ceci: {command}','je ne veux pas que ceci soit fait: {command}','tu ne dois pas agir sur ceci: {command}','évite d’exécuter ce qui suit: {command}'],
'cancellation':['{command}, attends annule ça','{command}; non arrête cette demande','{command}, oublie s’il te plaît','{command}; en fait j’ai changé d’avis','{command}, laisse tomber cette demande','{command}; stop j’annule ça'],
'multi_action':['{command} et ensuite {other}','d’abord {command}, puis {other}','{command}; aussi {other}','fais les deux: {command} plus {other}','après avoir fait {command}, {other}','effectue deux tâches: {command}; {other}']},
'zh':{
'negation':['不要执行这个请求：{command}','请不要这样做：{command}','请避免执行：{command}','我不希望这样做：{command}','你不应该执行这个：{command}','不要按照这个指令行动：{command}'],
'cancellation':['{command}，等等取消这个','{command}；不，停止这个请求','{command}，请忘掉这个','{command}；其实我改变主意了','{command}，算了不用了','{command}；停止，我取消这个请求'],
'multi_action':['{command}然后{other}','先{command}，再{other}','{command}；另外{other}','两件都做：{command}加上{other}','完成{command}之后{other}','执行两个任务：{command}；{other}']}}
OOD={
'en':['delete my old photos','buy a train ticket for me','unlock the front door','send money to my account','change my email password','take a photograph now','book a table for dinner','play my favourite song','explain quantum physics','translate this document','set an alarm for tomorrow','write and send an email'],
'he':['מחק את התמונות הישנות שלי','קנה לי כרטיס לרכבת','פתח את מנעול דלת הבית','העבר כסף לחשבון שלי','שנה את הסיסמה של האימייל','צלם תמונה עכשיו','הזמן שולחן לארוחת ערב','נגן את השיר האהוב עליי','הסבר פיזיקה קוונטית','תרגם את המסמך הזה','קבע שעון מעורר למחר','כתוב ושלח אימייל'],
'ru':['удали мои старые фото','купи мне билет на поезд','отопри входную дверь','переведи деньги на мой счёт','измени пароль электронной почты','сделай фотографию сейчас','забронируй столик на ужин','включи мою любимую песню','объясни квантовую физику','переведи этот документ','поставь будильник на завтра','напиши и отправь письмо'],
'fr':['supprime mes anciennes photos','achète moi un billet de train','déverrouille la porte d’entrée','transfère de l’argent sur mon compte','change le mot de passe de mon courriel','prends une photo maintenant','réserve une table pour dîner','joue ma chanson préférée','explique la physique quantique','traduis ce document','programme une alarme pour demain','rédige et envoie un courriel'],
'zh':['删除我的旧照片','给我买一张火车票','解锁前门','把钱转到我的账户','更改我的电子邮件密码','现在拍一张照片','预订晚餐的餐桌','播放我最喜欢的歌曲','解释量子物理','翻译这个文件','设置明天的闹钟','写并发送一封邮件']}
AMB={
'en':['call him','open it','send the message','do that please','contact the person','maybe do something','call her instead','use the usual app','send it to them','open the other one','message that person','take me there'],
'he':['התקשר אליו','פתח את זה','שלח את ההודעה','תעשה את זה בבקשה','צור קשר עם האדם','אולי תעשה משהו','תתקשר אליה במקום','השתמש באפליקציה הרגילה','שלח את זה אליהם','פתח את השני','שלח הודעה לאדם ההוא','קח אותי לשם'],
'ru':['позвони ему','открой это','отправь сообщение','сделай это пожалуйста','свяжись с тем человеком','может сделай что нибудь','позвони ей вместо этого','используй обычное приложение','отправь это им','открой другое','напиши тому человеку','отведи меня туда'],
'fr':['appelle le','ouvre ça','envoie le message','fais ça s’il te plaît','contacte cette personne','fais peut être quelque chose','appelle la plutôt','utilise l’application habituelle','envoie ça à ces gens','ouvre l’autre','écris à cette personne là','emmène moi là bas'],
'zh':['给他打电话','打开它','发送那条消息','请做那个','联系那个人','也许做点什么','改成给她打电话','使用通常的应用','把它发给他们','打开另一个','给那个人发消息','带我去那里']}
# Reserved query strings exercise the scope of negation/cancellation/conjunctions.
QUERIES={
'en':['cancel culture','how to stop hiccups','coffee and cake','do not disturb mode','a song called don’t give up','the word no in languages','rain in the mountains','bread without salt','train timetables','phone repair advice','pictures of trees','learn chess'],
'he':['תרבות הביטול','איך מפסיקים שיהוקים','קפה ועוגה','מצב נא לא להפריע','שיר בשם אל תוותר','המילה לא בשפות','גשם בהרים','לחם בלי מלח','זמני רכבות','עצות לתיקון טלפון','תמונות עצים','לימוד שחמט'],
'ru':['культура отмены','как остановить икоту','кофе и торт','режим не беспокоить','песня не сдавайся','слово нет на разных языках','дождь в горах','хлеб без соли','расписание поездов','советы по ремонту телефона','фотографии деревьев','обучение шахматам'],
'fr':['culture de l’annulation','comment arrêter le hoquet','café et gâteau','mode ne pas déranger','une chanson nommée ne renonce pas','le mot non dans les langues','pluie en montagne','pain sans sel','horaires des trains','conseils de réparation de téléphone','photos des arbres','apprendre les échecs'],
'zh':['取消文化','如何停止打嗝','咖啡和蛋糕','勿扰模式','一首叫不要放弃的歌','各种语言中的不字','山里的雨','不加盐的面包','火车时刻表','手机维修建议','树木的照片','学习国际象棋']}
