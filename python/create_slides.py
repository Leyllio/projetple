from pathlib import Path

from PIL import Image
from pptx import Presentation
from pptx.dml.color import RGBColor
from pptx.enum.text import PP_ALIGN
from pptx.util import Inches, Pt


ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / "slides" / "presentation.pptx"
BLUE = RGBColor(25, 67, 110)
DARK = RGBColor(35, 42, 52)


def add_title(slide, text):
    box = slide.shapes.add_textbox(Inches(0.65), Inches(0.35), Inches(12), Inches(0.7))
    paragraph = box.text_frame.paragraphs[0]
    paragraph.text = text
    paragraph.font.size = Pt(28)
    paragraph.font.bold = True
    paragraph.font.color.rgb = BLUE


def add_bullet_slide(presentation, title, bullets):
    slide = presentation.slides.add_slide(presentation.slide_layouts[6])
    add_title(slide, title)
    box = slide.shapes.add_textbox(Inches(0.9), Inches(1.45), Inches(11.5), Inches(5.5))
    frame = box.text_frame
    frame.word_wrap = True
    for index, text in enumerate(bullets):
        paragraph = frame.paragraphs[0] if index == 0 else frame.add_paragraph()
        paragraph.text = f"• {text}"
        paragraph.font.size = Pt(21)
        paragraph.font.color.rgb = DARK
        paragraph.space_after = Pt(16)
    return slide


def add_chart_slide(presentation, title, image_path, caption):
    slide = presentation.slides.add_slide(presentation.slide_layouts[6])
    add_title(slide, title)
    with Image.open(image_path) as image:
        width, height = image.size
    max_width = Inches(12.0)
    max_height = Inches(5.55)
    scale = min(max_width / width, max_height / height)
    picture_width = int(width * scale)
    picture_height = int(height * scale)
    slide.shapes.add_picture(
        str(image_path),
        (presentation.slide_width - picture_width) // 2,
        Inches(1.25),
        width=picture_width,
        height=picture_height,
    )
    box = slide.shapes.add_textbox(Inches(0.8), Inches(6.9), Inches(11.8), Inches(0.35))
    paragraph = box.text_frame.paragraphs[0]
    paragraph.text = caption
    paragraph.font.size = Pt(12)
    paragraph.alignment = PP_ALIGN.CENTER


def main():
    presentation = Presentation()
    presentation.slide_width = Inches(13.333)
    presentation.slide_height = Inches(7.5)

    title_slide = presentation.slides.add_slide(presentation.slide_layouts[6])
    title_box = title_slide.shapes.add_textbox(Inches(1.0), Inches(2.0), Inches(11.3), Inches(1.8))
    title_frame = title_box.text_frame
    title_frame.text = "Analyse du matchmaking\nClash Royale"
    for paragraph in title_frame.paragraphs:
        paragraph.font.size = Pt(36)
        paragraph.font.bold = True
        paragraph.font.color.rgb = BLUE
        paragraph.alignment = PP_ALIGN.CENTER
    subtitle = title_slide.shapes.add_textbox(Inches(2.0), Inches(4.2), Inches(9.3), Inches(0.7))
    subtitle.text_frame.text = "Projet de programmation à large échelle — Hadoop MapReduce"
    subtitle.text_frame.paragraphs[0].font.size = Pt(20)
    subtitle.text_frame.paragraphs[0].alignment = PP_ALIGN.CENTER

    add_bullet_slide(presentation, "Question étudiée", [
        "Le choix de l’adversaire est-il indépendant des decks joués ?",
        "Comparer, pour chaque paire (u,v), le nombre observé au nombre attendu.",
        "Attendu sous indépendance : E[N(u,v)] = N(u) × N(v) / N_all.",
        "Une régression idéale a une pente proche de 1.",
    ])
    add_bullet_slide(presentation, "Données et nettoyage", [
        "Master dataset : environ 35 millions de parties en JSONL.",
        "Validation des deux decks de huit cartes et extraction du gagnant.",
        "Déduplication exacte, déduplication miroir par decks/round/buckets, puis déduplication finale.",
        "Sortie nettoyée finale : un objet JSON normalisé par ligne.",
    ])
    add_bullet_slide(presentation, "Graphe des rencontres", [
        "Nœuds : cartes ou sous-decks, avec occurrence et victoires.",
        "Arêtes non orientées : paire canonique et nombre de rencontres.",
        "Les victoires des deux côtés sont conservées.",
        "Les jobs de nœuds et d’arêtes sont exécutés en parallèle.",
    ])
    add_bullet_slide(presentation, "Statistiques et analyse", [
        "Le nombre attendu est calculé à partir des fréquences des nœuds.",
        "Python calcule pente, ordonnée à l’origine, R² et résidus.",
        "Les nuages de points montrent l’observé face à l’attendu et la régression.",
        "Les résultats actuels sont exploratoires; le master a également été analysé.",
    ])
    add_bullet_slide(presentation, "Résultats à l'échelle", [
        "Cartes : 100K pente 7,647; 1M 7,693; 10M 7,725.",
        "Master, cartes : 37,6 M parties; 7 381 paires; pente 7,690; R² 0,973.",
        "Master, decks complets : 31 182 348 paires; pente 1,149610; R² 0,870.",
        "L’uniformité est rejetée dans les deux modes; le χ²/ddl reste descriptif.",
    ])
    add_chart_slide(
        presentation,
        "Observé vs attendu — 100K",
        ROOT / "data" / "generated" / "resultat_100K.png",
        "Droite rouge : régression linéaire. Diagonale grise : observé = attendu.",
    )
    add_chart_slide(
        presentation,
        "Observé vs attendu — Master, cartes",
        ROOT / "data" / "generated" / "resultat_full.png",
        "Droite rouge : régression linéaire. Diagonale grise : observé = attendu.",
    )
    add_chart_slide(
        presentation,
        "Observé vs attendu — Master, decks complets",
        ROOT / "data" / "generated" / "resultat_full_size8.png",
        "Échantillon de 31 183 paires. Droite rouge : régression linéaire.",
    )
    add_bullet_slide(presentation, "Performance et suite", [
        "Temps mur final : 100K 147 s; 1M 218 s; 10M 276 s; master 326 s après optimisation (−29 %).",
        "Avec a archétypes par deck : 2a émissions de nœuds et jusqu’à a² émissions d’arêtes par partie.",
        "Cartes seules : 64 émissions d’arêtes; tailles 1–8 : jusqu’à 65 025 par partie.",
        "Sous-decks 1–8 sur 100K : 4,15 Md d’arêtes, pente 256,284, R² 0,959, χ²/ddl 1 161 048,6 en 957 s.",
        "Les compteurs détaillés Map/Reduce sont consignés dans les CSV du dossier data/generated/.",
    ])
    presentation.save(OUTPUT)
    print(OUTPUT)


if __name__ == "__main__":
    main()
