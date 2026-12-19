package dev.vibribbonee.backpackart.play

/** Our own word lists: everyday words, nothing rude, for guessing games. */
object Words {
    val FIVE: List<String> = """
        about above actor adult after again agree alarm album alien alive allow alone along angel anger angle apple
        apron arena argue armor arrow aside award awake badge baker beach beard beast begin being bench berry bikes
        birds black blade blank blast blend bless blind block bloom board boats bonus books boots brain brave bread
        break brick bride brush build bunny burst buyer cabin cable camel candy cards cargo carry catch cause chain
        chair chalk charm chart chase cheap check cheek cheer chess chest chief child chill choir cider claim class
        clean clear clerk click cliff climb clock close cloth cloud clown coach coast cocoa color comet coral couch
        count court cover craft crane crash crawl cream crisp crowd crown crumb crust curly curve cycle daily dance
        darts delta diary dizzy dough dozen draft drama dream dress drink drive drums eager eagle early earth eight
        elbow empty enjoy enter equal error event exact extra fable faint fairy faith false fancy feast fence ferry
        fever field fifty final flame flash fleet float flock floor flour fluid flute focus foggy force forge
        found frame fresh frost fruit funny furry fuzzy giant glass globe glove grace grain grand grape grass
        great green greet grill group grove guard guess guest guide happy harsh heart heavy hello hippo hobby honey
        horse hotel house human humor icing ideal igloo image input irony ivory jelly jewel joint jolly juice jumpy
        kayak kebab knife knock koala label lemon level light lilac limit linen llama lodge lucky lunar lunch magic
        major mango maple march marsh match medal melon merry metal meter minty mixer model money month moose motor
        mouse mouth movie muddy music nacho nerve never night ninja noble noise north novel nurse ocean offer olive
        onion opera orbit order otter outer owner paint panda panel paper party pasta patch peach pearl pedal penny
        piano picks pilot pinch pixel pizza place plain plane plant plate plaza plush poems point polar porch power
        press price pride prize proud puppy queen quest quick quiet quilt quote radar radio rainy ranch range raven
        reach ready relax remix rhyme rider ridge right river roast robin robot rocky rodeo roots round route royal
        ruler rusty salad sauce scale scarf scene scoop scout seven shade shake shape share shark sheep shell shine
        shirt shoes shore short shout sight skate skill skirt skunk sleep slice slide smile smoke snack snail snake
        sneak snowy solar sound south space spark spice spike spine spoon sport spray squad stack stage stamp stand
        stars steam steel stick stone stool storm story stove straw strip sugar sunny super swamp sweet swing sword
        table tacos teeth thank theme thick thing think three throw thumb tiger toast today token topic torch total
        tower toxic track trade trail train treat trend trick truck truly trunk tulip tuner twins uncle under unity
        upper urban vapor video vinyl viola visit vocal voice wafer wagon waltz watch water whale wheat wheel while
        white whole wings witch woman world worry wrist yacht yearn young youth zebra zesty
    """.split(Regex("\\s+")).filter { it.length == 5 }.map { it.uppercase() }.distinct()

    val LONG: List<String> = """
        backpack balloon banana blanket bicycle birthday butterfly cactus campfire candle carnival castle chocolate
        compass concert cupcake dinosaur dolphin dragon elephant festival firework flamingo garden giraffe glitter
        guitar hamster hedgehog island jellyfish journey kangaroo keyboard kitchen lantern lighthouse lobster magnet
        marble meadow mermaid monster mountain mushroom necklace octopus orchestra pancake parrot peacock penguin
        pepper pickle pillow pirate planet popcorn pretzel pumpkin puzzle rainbow rocket sandwich scooter seahorse
        skeleton snowman spaceship spider squirrel starfish strawberry submarine sunflower teapot telescope thunder
        tornado tractor treasure trumpet turtle umbrella unicorn vampire volcano waffle walrus waterfall whistle
        window wizard zipper
    """.split(Regex("\\s+")).filter { it.length >= 5 }.map { it.uppercase() }.distinct()
}
