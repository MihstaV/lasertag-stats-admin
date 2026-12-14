package ru.ltclub.common;

/** Presets of the official PC program (LasertagSetup 8.6.5): by weapon, classes, tactical and quest. Generated from its .preset files. */
public final class BuiltinPresets {
    private BuiltinPresets() {}

    public static final String[][] GROUPS_NAMES_NOTES = {
            {"Оружие", "Штурмовая винтовка, автомат, автоматический карабин", ""},
            {"Оружие", "Полуавтоматическая снайперская винтовка", ""},
            {"Оружие", "Пистолет-пулемёт", ""},
            {"Оружие", "Пулемёт", ""},
            {"Оружие", "Пистолет", ""},
            {"Оружие", "Тяжёлая снайперская винтовка", ""},
            {"Оружие", "Дробовик", ""},
            {"Оружие", "Пистолет с глушителем", ""},
            {"Оружие", "Гранатомёт", ""},
            {"Классы", "Штурмовик", "AK-74, АКСУ, MP514-Terminator, M16, Destroyer, ColtM4, SCAR, G36"},
            {"Классы", "Снайпер", "СВДС, Винторез, МП512, AWP, MP514O"},
            {"Классы", "Пулемётчик", "РПK-74, ПКМ, FN Minimi, ППШ"},
            {"Классы", "Медик", "TIREX, Eraser, Страж, УЗИ, MP-5, UMG"},
            {"Классы", "Разведчик", "Хитмен, Грач, Walther SG-9000"},
            {"Классы", "Спортивный - Штурмовик", ""},
            {"Классы", "Спортивный - Снайпер", ""},
            {"Классы", "Спортивный - Пулемётчик", ""},
            {"Классы", "Спортивный - Медик", ""},
            {"Классы", "Спортивный - Разведчик", ""},
            {"Тактические и квесты", "Тактический - Штурмовик", ""},
            {"Тактические и квесты", "Тактический - Снайпер", ""},
            {"Тактические и квесты", "Тактический - Пулемётчик", ""},
            {"Тактические и квесты", "Тактический - Медик", ""},
            {"Тактические и квесты", "Тактический - Разведчик", ""},
            {"Тактические и квесты", "Терминатор (КВЕСТ)", ""},
            {"Тактические и квесты", "Зомби (КВЕСТ)", ""},
            {"Тактические и квесты", "Последний герой (КВЕСТ)", ""},
    };

    /** key=value pairs, same order as GROUPS_NAMES_NOTES. SemultFire: 1 single, 2..254 burst, 255 automatic. */
    public static final String[] VALUES = {
            "TagerType=1;Health=100;Damage=9;Magazines=12;MagazineCapacity=30;ReloadTime=3;SemultFire=255;FireRate=560;ShotPower=100;Overheating=255;FriendlyFire=0;AutoReload=0;ShockTime=800;Invulnerability=700;IdleTime=60;ReloadType=1;TagerIRReceiverDisable=1;BacklightLevel=0;HelmetHueOnHitted=0;RifleBreakTime=3;FireSoundVolume=16;EventSoundVolume=8;RoundTime=0;RegenerationInterval=0;AutorespawnTime=0;BleedingInterval=0;BleedingHitLevel=100;ScreenDisable=0",
            "TagerType=2;Health=100;Damage=13;Magazines=10;MagazineCapacity=20;ReloadTime=4;SemultFire=1;FireRate=400;ShotPower=100;Overheating=255;FriendlyFire=0;AutoReload=0;ShockTime=800;Invulnerability=700;IdleTime=60;ReloadType=1;TagerIRReceiverDisable=1;BacklightLevel=0;HelmetHueOnHitted=0;RifleBreakTime=3;FireSoundVolume=16;EventSoundVolume=8;RoundTime=0;RegenerationInterval=0;AutorespawnTime=0;BleedingInterval=0;BleedingHitLevel=100;ScreenDisable=0",
            "TagerType=3;Health=100;Damage=9;Magazines=12;MagazineCapacity=30;ReloadTime=3;SemultFire=255;FireRate=620;ShotPower=100;Overheating=255;FriendlyFire=0;AutoReload=0;ShockTime=800;Invulnerability=700;IdleTime=60;ReloadType=1;TagerIRReceiverDisable=1;BacklightLevel=0;HelmetHueOnHitted=0;RifleBreakTime=3;FireSoundVolume=16;EventSoundVolume=8;RoundTime=0;RegenerationInterval=0;AutorespawnTime=0;BleedingInterval=0;BleedingHitLevel=100;ScreenDisable=0",
            "TagerType=4;Health=100;Damage=11;Magazines=10;MagazineCapacity=75;ReloadTime=5;SemultFire=255;FireRate=640;ShotPower=100;Overheating=255;FriendlyFire=0;AutoReload=0;ShockTime=800;Invulnerability=700;IdleTime=60;ReloadType=1;TagerIRReceiverDisable=1;BacklightLevel=0;HelmetHueOnHitted=0;RifleBreakTime=3;FireSoundVolume=16;EventSoundVolume=8;RoundTime=0;RegenerationInterval=0;AutorespawnTime=0;BleedingInterval=0;BleedingHitLevel=100;ScreenDisable=0",
            "TagerType=5;Health=100;Damage=9;Magazines=10;MagazineCapacity=10;ReloadTime=2;SemultFire=255;FireRate=300;ShotPower=100;Overheating=255;FriendlyFire=0;AutoReload=0;ShockTime=800;Invulnerability=700;IdleTime=60;ReloadType=1;TagerIRReceiverDisable=1;BacklightLevel=0;HelmetHueOnHitted=0;RifleBreakTime=3;FireSoundVolume=16;EventSoundVolume=8;RoundTime=0;RegenerationInterval=0;AutorespawnTime=0;BleedingInterval=0;BleedingHitLevel=100;ScreenDisable=0",
            "TagerType=6;Health=100;Damage=14;Magazines=10;MagazineCapacity=10;ReloadTime=3;SemultFire=1;FireRate=50;ShotPower=100;Overheating=255;FriendlyFire=0;AutoReload=0;ShockTime=800;Invulnerability=700;IdleTime=60;ReloadType=1;TagerIRReceiverDisable=1;BacklightLevel=0;HelmetHueOnHitted=0;RifleBreakTime=3;FireSoundVolume=16;EventSoundVolume=8;RoundTime=0;RegenerationInterval=0;AutorespawnTime=0;BleedingInterval=0;BleedingHitLevel=100;ScreenDisable=0",
            "TagerType=7;Health=100;Damage=12;Magazines=10;MagazineCapacity=8;ReloadTime=4;SemultFire=1;FireRate=500;ShotPower=100;Overheating=255;FriendlyFire=0;AutoReload=0;ShockTime=800;Invulnerability=700;IdleTime=60;ReloadType=1;TagerIRReceiverDisable=1;BacklightLevel=0;HelmetHueOnHitted=0;RifleBreakTime=3;FireSoundVolume=16;EventSoundVolume=8;RoundTime=0;RegenerationInterval=0;AutorespawnTime=0;BleedingInterval=0;BleedingHitLevel=100;ScreenDisable=0",
            "TagerType=8;Health=100;Damage=8;Magazines=10;MagazineCapacity=10;ReloadTime=2;SemultFire=1;FireRate=300;ShotPower=100;Overheating=255;FriendlyFire=0;AutoReload=0;ShockTime=800;Invulnerability=700;IdleTime=60;ReloadType=1;TagerIRReceiverDisable=1;BacklightLevel=0;HelmetHueOnHitted=0;RifleBreakTime=3;FireSoundVolume=16;EventSoundVolume=8;RoundTime=0;RegenerationInterval=0;AutorespawnTime=0;BleedingInterval=0;BleedingHitLevel=100;ScreenDisable=0",
            "TagerType=9;Health=100;Damage=15;Magazines=6;MagazineCapacity=1;ReloadTime=15;SemultFire=1;FireRate=50;ShotPower=100;Overheating=255;FriendlyFire=0;AutoReload=0;ShockTime=800;Invulnerability=700;IdleTime=60;ReloadType=1;TagerIRReceiverDisable=1;BacklightLevel=0;HelmetHueOnHitted=0;RifleBreakTime=3;FireSoundVolume=16;EventSoundVolume=8;RoundTime=0;RegenerationInterval=0;AutorespawnTime=0;BleedingInterval=0;BleedingHitLevel=100;ScreenDisable=0",
            "TagerType=1;Health=100;Damage=9;Magazines=16;MagazineCapacity=30;ReloadTime=3;SemultFire=255;FireRate=580;ShotPower=100;Overheating=255;FriendlyFire=0;AutoReload=0;ShockTime=800;Invulnerability=700;IdleTime=60",
            "TagerType=2;Health=100;Damage=13;Magazines=12;MagazineCapacity=10;ReloadTime=3;SemultFire=1;FireRate=120;ShotPower=100;Overheating=255;FriendlyFire=0;AutoReload=0;ShockTime=800;Invulnerability=700;IdleTime=60",
            "TagerType=4;Health=100;Damage=9;Magazines=10;MagazineCapacity=45;ReloadTime=4;SemultFire=255;FireRate=600;ShotPower=100;Overheating=255;FriendlyFire=0;AutoReload=0;ShockTime=800;Invulnerability=700;IdleTime=60",
            "TagerType=3;Health=100;Damage=9;Magazines=18;MagazineCapacity=30;ReloadTime=3;SemultFire=5;FireRate=620;ShotPower=100;Overheating=255;FriendlyFire=0;AutoReload=0;ShockTime=800;Invulnerability=700;IdleTime=60",
            "TagerType=5;Health=100;Damage=9;Magazines=20;MagazineCapacity=18;ReloadTime=2;SemultFire=1;FireRate=450;ShotPower=100;Overheating=255;FriendlyFire=0;AutoReload=0;ShockTime=800;Invulnerability=700;IdleTime=60",
            "TagerType=1;Health=100;Damage=5;Magazines=16;MagazineCapacity=30;ReloadTime=3;SemultFire=255;FireRate=580;ShotPower=100;Overheating=255;FriendlyFire=0;AutoReload=0;ShockTime=300;Invulnerability=200;IdleTime=60",
            "TagerType=2;Health=100;Damage=8;Magazines=12;MagazineCapacity=10;ReloadTime=3;SemultFire=1;FireRate=300;ShotPower=100;Overheating=255;FriendlyFire=0;AutoReload=0;ShockTime=300;Invulnerability=200;IdleTime=60",
            "TagerType=4;Health=100;Damage=5;Magazines=10;MagazineCapacity=45;ReloadTime=4;SemultFire=255;FireRate=600;ShotPower=100;Overheating=255;FriendlyFire=0;AutoReload=0;ShockTime=300;Invulnerability=200;IdleTime=60",
            "TagerType=3;Health=100;Damage=5;Magazines=18;MagazineCapacity=30;ReloadTime=3;SemultFire=5;FireRate=620;ShotPower=100;Overheating=255;FriendlyFire=0;AutoReload=0;ShockTime=300;Invulnerability=200;IdleTime=60",
            "TagerType=5;Health=100;Damage=5;Magazines=20;MagazineCapacity=18;ReloadTime=2;SemultFire=1;FireRate=450;ShotPower=100;Overheating=255;FriendlyFire=0;AutoReload=0;ShockTime=300;Invulnerability=200;IdleTime=60",
            "TagerType=1;Health=100;Damage=9;Magazines=16;MagazineCapacity=30;ReloadTime=3;SemultFire=255;FireRate=580;ShotPower=100;Overheating=255;FriendlyFire=0;AutoReload=0;ShockTime=800;Invulnerability=700;IdleTime=60",
            "TagerType=2;Health=100;Damage=13;Magazines=12;MagazineCapacity=10;ReloadTime=3;SemultFire=1;FireRate=120;ShotPower=100;Overheating=255;FriendlyFire=0;AutoReload=0;ShockTime=800;Invulnerability=700;IdleTime=60",
            "TagerType=4;Health=100;Damage=11;Magazines=10;MagazineCapacity=45;ReloadTime=4;SemultFire=255;FireRate=600;ShotPower=100;Overheating=255;FriendlyFire=0;AutoReload=0;ShockTime=800;Invulnerability=700;IdleTime=60",
            "TagerType=3;Health=100;Damage=9;Magazines=18;MagazineCapacity=30;ReloadTime=3;SemultFire=5;FireRate=620;ShotPower=100;Overheating=255;FriendlyFire=0;AutoReload=0;ShockTime=800;Invulnerability=700;IdleTime=60",
            "TagerType=5;Health=100;Damage=9;Magazines=20;MagazineCapacity=18;ReloadTime=2;SemultFire=1;FireRate=450;ShotPower=100;Overheating=255;FriendlyFire=0;AutoReload=0;ShockTime=800;Invulnerability=700;IdleTime=60",
            "TagerType=1;Health=200;Damage=13;Magazines=40;MagazineCapacity=50;ReloadTime=1;SemultFire=255;FireRate=640;ShotPower=100;Overheating=255;FriendlyFire=0;AutoReload=0;ShockTime=800;Invulnerability=700;IdleTime=60",
            "TagerType=1;Health=100;Damage=0;Magazines=30;MagazineCapacity=50;ReloadTime=3;SemultFire=255;FireRate=630;ShotPower=100;Overheating=255;FriendlyFire=0;AutoReload=0;ShockTime=1000;Invulnerability=1000;IdleTime=60",
            "TagerType=1;Health=4;Damage=0;Magazines=30;MagazineCapacity=30;ReloadTime=3;SemultFire=3;FireRate=500;ShotPower=100;Overheating=255;FriendlyFire=255;AutoReload=0;ShockTime=1000;Invulnerability=1000;IdleTime=60",
    };
}
