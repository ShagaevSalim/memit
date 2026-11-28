package dev.memit.app;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Selects the overlay once per capture. Rendering and transport are separate. */
public final class OverlayGenerator {
    public enum Type { TEXT_ONLY, TEXT_AND_EMOJI, EMOJI_ONLY }
    public static final class Overlay {
        public final Type type;
        public final String text, emoji;
        public final int position;
        Overlay(Type type,String text,String emoji,int position){this.type=type;this.text=text;this.emoji=emoji;this.position=position;}
    }
    private static final List<String> PHRASES=Collections.unmodifiableList(Arrays.asList(
        // Existing phrases remain in the same uniformly sampled pool.
        "я в шоке","снова понедельник","помогите","это я","жиза","как же так","ну и ладно","мне норм","я устал","вот так вот",
        "приемлемо","ок","норм","пойдет","бывает","понятно","ясно","ладно","допустим","согласен","одобряю","сойдет","годится","неплохо","хорошо","отлично","замечательно","прекрасно","уверенно","стабильно",
        "сомнительно","осуждаю","не одобряю","спорно","не понял","вопросики","зачем","почему","серьезно?","ну и ну","ну такое","не очень","печально","тяжело","жесть","ужас","кошмар","мда","эх","увы",
        "легендарно","гениально","мощно","база","факт","реально","именно","имба","пик","сильно","мудро","солидно","уважаемо","достойно","культурно","официально","объективно","логично","закономерно",
        "без комментариев","так и живем","ничего нового","все по плану","как обычно","в рамках нормы","без изменений","в процессе","работаем","держимся","существуем","наблюдаем","ожидаемо","зафиксировано","подтверждаю","принято","учтено","вопрос закрыт","без паники","ситуация штатная",
        "иче","ну конечно","да ладно","ого","ммм","ой","упс",
        "экземпляр","персонаж","субъект","объект","индивид","гражданин","товарищ","существо","организм","явление","феномен","артефакт","экспонат","событие","момент","контент","материал","результат","происходит","обстановка"));
    private static final List<String> EMOJIS=Collections.unmodifiableList(Arrays.asList(
        "🗿","🤡","💀","☠️","👺","👹","🤨","😐",
        "😭","😂","😔","😢","😡","😳","😱",
        "👍","👌","🤝","🫡","🔥","💯","🏆","👏",
        "🌹","🌷","🥀","🥰","💋","💅","🧠","👁️",
        "🐒","🦍","🐸","🐈","🐀","🐟","🐐","🐔",
        "🧱","🪑","🥔","🥚","🍞","🧌","🛐","🚬",
        "🙏","🤷","🤦","🥺","😎","🤓","🤯","🥴"));
    private final Random random;
    public OverlayGenerator(){this(new Random());}
    public OverlayGenerator(Random random){this.random=random;}
    public Overlay generate(){int roll=random.nextInt(100);Type type=roll<40?Type.TEXT_ONLY:roll<80?Type.TEXT_AND_EMOJI:Type.EMOJI_ONLY;String text=type==Type.EMOJI_ONLY?null:pick(PHRASES);String emoji=type==Type.TEXT_ONLY?null:pick(EMOJIS);return new Overlay(type,text,emoji,random.nextInt(3));}
    private String pick(List<String> values){return values.get(random.nextInt(values.size()));}
    public static List<String> phrases(){return PHRASES;}
    public static List<String> emojis(){return EMOJIS;}
}
