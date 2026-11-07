"""v6 authored phrasings for the four questions the phone answers offline. Split like v5: he/en
lists by position (last 3 test, 2 calibration, 2 development, rest train); ru/fr/zh lists of 5
(0-2 train, 3 validation, 4 test). Entity pools, padding and wrappers are v5's.
Assistant-authored synthetic data; independent human review is still pending.
"""
import importlib.util
from pathlib import Path

_s = importlib.util.spec_from_file_location('v5_spec', Path(__file__).resolve().parent.parent / 'v5' / 'spec.py')
V5 = importlib.util.module_from_spec(_s)
_s.loader.exec_module(V5)

split_long, split_short = V5.split_long, V5.split_short
WRAPPERS, PADDING, APPS, RELATIONS, NAMES = V5.WRAPPERS, V5.PADDING, V5.APPS, V5.RELATIONS, V5.NAMES
QUERIES, SETTINGS, TIMES, DURATIONS, MESSENGERS = V5.QUERIES, V5.SETTINGS, V5.TIMES, V5.DURATIONS, V5.MESSENGERS

CORES = {
    'en': {
        'ask_time': 'what time is it|what’s the time|what is the time now|tell me the time|time please|what time is it now|do you know what time it is|what’s the time right now|current time|the time|give me the time|got the time|what hour is it|check the time|say the time|how late is it|what’s the exact time|time check|could you tell me the time|what time have we got|what does the clock say|is it late already what time is it',
        'ask_date': 'what’s the date|what is today’s date|what day is it|what day is it today|today’s date|the date please|tell me the date|what’s the date today|which day of the week is it|what month is it|date|what’s today|what day of the month is it|give me today’s date|what’s the day today|is today Monday|say the date|current date|could you tell me what day it is|what date is it|remind me what day it is|which date is today',
        'ask_battery': 'how much battery do I have|battery level|what’s my battery at|how much battery is left|battery percentage|how much charge is left|how charged is my phone|check my battery|is my battery low|battery status|what percent is my battery|how much power do I have left|tell me the battery level|is the phone charged|how much juice is left|battery left|do I need to charge my phone|show the battery percentage|is my phone charging|what’s the battery|could you check the battery|how full is the battery',
        'ask_alarm': 'when is my alarm|is my alarm set|what time is my alarm|when is my next alarm|do I have an alarm set|what time will my alarm go off|next alarm|is there an alarm for tomorrow|when will my alarm ring|check my alarm|did I set an alarm|my next alarm|what alarm do I have|when does my alarm go off|is an alarm on|am I set to wake up|tell me when my alarm is|is the alarm on for the morning|what time am I waking up|have I got an alarm|could you check when my alarm rings|when do I wake up tomorrow',
    },
    'he': {
        'ask_time': 'מה השעה|מה השעה עכשיו|כמה השעה|תגיד לי מה השעה|תגידי לי מה השעה|השעה בבקשה|מה השעה כרגע|אתה יודע מה השעה|את יודעת מה השעה|מה השעה בדיוק|תגיד לי את השעה|איזו שעה עכשיו|השעה|תבדוק מה השעה|תבדקי מה השעה|כמה זה עכשיו|מה השעה אצלנו|תגיד מה השעה|כבר מאוחר מה השעה|מה השעה עכשיו בדיוק|אפשר לדעת מה השעה|תוכל להגיד לי מה השעה',
        'ask_date': 'מה התאריך|מה התאריך היום|איזה יום היום|איזה יום זה היום|תאריך|התאריך של היום|תגיד לי מה התאריך|תגידי לי איזה יום היום|באיזה תאריך אנחנו|איזה חודש עכשיו|מה היום|היום יום שני|כמה בחודש היום|תגיד את התאריך|איזה יום בשבוע היום|מה התאריך העברי|תזכיר לי איזה יום היום|תאריך של היום בבקשה|אתה יודע איזה יום היום|מה התאריך עכשיו|אפשר לדעת מה התאריך|תוכלי להגיד לי איזה יום היום',
        'ask_battery': 'כמה סוללה נשארה|כמה סוללה יש לי|כמה בטריה יש|מצב הסוללה|כמה אחוז סוללה|כמה אחוזים יש לי|הסוללה חלשה|כמה נשאר בסוללה|תבדוק את הסוללה|תבדקי את הסוללה|אחוז סוללה|כמה טעון הטלפון|הטלפון טעון|אני צריך להטעין|הטלפון בטעינה|כמה בטריה נשארה|רמת הסוללה|כמה סוללה|תגיד לי כמה סוללה יש|כמה אחוז נשאר לי|אפשר לדעת כמה סוללה יש|תוכל לבדוק כמה סוללה נשארה',
        'ask_alarm': 'מתי השעון המעורר|השעון המעורר מכוון|לאיזו שעה מכוון השעון המעורר|מתי המעורר הבא|יש לי שעון מעורר|יש לי מעורר מחר|מתי אני קם מחר|לאיזו שעה המעורר|תבדוק את השעון המעורר|כיוונתי שעון מעורר|המעורר הבא|מתי יצלצל המעורר|יש מעורר לבוקר|תגיד לי מתי המעורר|על מה מכוון המעורר|השעון המעורר דלוק|מתי אני צריך לקום|תבדקי מתי המעורר שלי|יש לי השכמה מחר|באיזו שעה המעורר מצלצל|אפשר לדעת מתי המעורר|תוכל לבדוק אם יש לי מעורר',
    },
    'ru': {
        'ask_time': 'который час|сколько времени|скажи время|сколько сейчас времени|подскажи который час',
        'ask_date': 'какое сегодня число|какой сегодня день|какая сегодня дата|скажи дату|какой день недели сегодня',
        'ask_battery': 'сколько заряда осталось|уровень заряда|сколько процентов батареи|проверь батарею|сколько осталось батареи',
        'ask_alarm': 'когда мой будильник|будильник стоит|на сколько стоит будильник|когда следующий будильник|во сколько я встаю завтра',
    },
    'fr': {
        'ask_time': 'quelle heure est il|il est quelle heure|dis moi l’heure|l’heure s’il te plaît|tu as l’heure',
        'ask_date': 'quelle est la date|on est quel jour|quel jour sommes nous|la date d’aujourd’hui|c’est quel jour aujourd’hui',
        'ask_battery': 'combien de batterie reste|niveau de batterie|pourcentage de batterie|vérifie la batterie|il me reste combien de batterie',
        'ask_alarm': 'quand sonne mon réveil|mon réveil est réglé|à quelle heure est mon réveil|prochain réveil|j’ai une alarme demain',
    },
    'zh': {
        'ask_time': '现在几点|几点了|告诉我时间|现在什么时间|请问现在几点钟',
        'ask_date': '今天几号|今天星期几|今天是什么日期|告诉我日期|今天是几月几号',
        'ask_battery': '还剩多少电|电量多少|电池还有多少|查一下电量|手机还有多少电',
        'ask_alarm': '我的闹钟几点|闹钟设好了吗|下一个闹钟是几点|明天有闹钟吗|闹钟什么时候响',
    },
}

# Close to the questions but not answerable offline, or not about now: stay unknown.
NEAR_MISS = {
    'en': 'what’s the weather like|what time does the pharmacy close|what time is the game tonight|what time is it in Tokyo|when is Passover this year|how many days until my birthday|change the time zone|set the date|how long will my battery last|which app uses the most battery|who set this alarm|delete my alarm|what time did {contact} call|when is my next meeting|how old is {contact}|what’s the date of the election|what time is sunset|how fast does my phone charge|when was my last alarm|what time does {app} open|how long until noon|what’s the news today',
    'he': 'מה מזג האוויר|מתי נסגר בית המרקחת|באיזו שעה המשחק הערב|מה השעה בטוקיו|מתי פסח השנה|כמה ימים עד יום ההולדת שלי|תשנה את אזור הזמן|תשנה את התאריך|כמה זמן תחזיק הסוללה|איזו אפליקציה גומרת לי את הסוללה|מי כיוון את המעורר הזה|תמחק את השעון המעורר|מתי {contact} התקשר|מתי הפגישה הבאה שלי|בן כמה {contact}|מתי הבחירות|מתי השקיעה היום|כמה מהר הטלפון נטען|מתי היה המעורר האחרון|מתי {app} נפתח|כמה זמן עד הצהריים|מה החדשות היום',
    'ru': 'какая погода|во сколько закрывается аптека|который час в Токио|сколько дней до моего дня рождения|удали будильник',
    'fr': 'quel temps fait il|à quelle heure ferme la pharmacie|quelle heure est il à Tokyo|combien de jours avant mon anniversaire|supprime mon réveil',
    'zh': '天气怎么样|药店几点关门|东京现在几点|离我生日还有几天|删除闹钟',
}
