#!/usr/bin/env python3
# Script de test du pipeline complet

import subprocess
import sys
import os
import tempfile

SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))


def hadoop_classpath():
    """Récupère le classpath Hadoop, ou une chaîne vide s'il n'est pas disponible."""
    try:
        result = subprocess.run(
            ["hadoop", "classpath"],
            capture_output=True, text=True, check=True
        )
        return result.stdout.strip()
    except (FileNotFoundError, subprocess.CalledProcessError):
        print("ATTENTION: 'hadoop' introuvable, utilisation du jar seul comme classpath.")
        return ""


def run_test_sample():
    """Test sur l'échantillon de données"""
    print("=" * 70)
    print("TEST SUR ÉCHANTILLON (data/sample_raw.jsonl)")
    print("=" * 70)
    
    # Créer un répertoire temporaire pour la sortie
    with tempfile.TemporaryDirectory() as tmpdir:
        output_dir = os.path.join(tmpdir, "out")
        
        # Construire le classpath : classpath Hadoop + jar du projet
        jar_path = os.path.join(SCRIPT_DIR, "target", "ple-projet.jar")
        parts = [hadoop_classpath(), jar_path]
        classpath = os.pathsep.join(part for part in parts if part)
        
        sample_path = os.path.join(SCRIPT_DIR, "data", "sample_raw.jsonl")
        
        # Commande de test
        cmd = [
            "java", "-Djava.library.path=/usr/bigtop/3.3.0/usr/lib/hadoop/lib/native",
            "-cp", classpath,
            "ple.Main",
            "-Dmapreduce.framework.name=local",
            "-Dmapreduce.cluster.local.dir=" + os.path.join(tmpdir, "localdir"),
            "-Dple.archetype.sizes=1",
            "all",
            "file://" + sample_path,
            output_dir
        ]
        
        print(f"Commande: {' '.join(cmd)}")
        print()
        
        try:
            result = subprocess.run(cmd, capture_output=True, text=True, timeout=300)
            print("STDOUT:")
            print(result.stdout)
            
            if result.stderr:
                print("STDERR:")
                print(result.stderr)
            
            if result.returncode == 0:
                print("\n✓ Test échantillon: SUCCÈS")
                return True
            else:
                print(f"\n✗ Test échantillon: ÉCHEC (code {result.returncode})")
                return False
                
        except subprocess.TimeoutExpired:
            print("\n✗ Test échantillon: TIMEOUT (dépassement de 5 minutes)")
            return False
        except Exception as e:
            print(f"\n✗ Test échantillon: ERREUR {e}")
            return False


def test_analysis_script():
    """Test du script d'analyse Python"""
    print("\n" + "=" * 70)
    print("TEST DU SCRIPT D'ANALYSE PYTHON")
    print("=" * 70)
    
    # Créer un fichier de test
    test_stats = """u;v;count;winU;winV;countU;countV;prevision
00;01;2;1;1;3;3;0.250
00;02;1;0;1;3;4;0.333
01;02;3;2;1;3;4;0.500
"""
    
    analyse_script = os.path.join(SCRIPT_DIR, "python", "analyse.py")
    
    with tempfile.NamedTemporaryFile(mode='w', suffix='.csv', delete=False) as f:
        f.write(test_stats)
        temp_file = f.name
    
    try:
        # Tester le script de base
        print("\nTest sans options:")
        result = subprocess.run(
            ["python3", analyse_script, temp_file, "/tmp/test.svg"],
            capture_output=True, text=True
        )
        print(result.stdout)
        if result.stderr:
            print("STDERR:", result.stderr)
        
        if result.returncode == 0:
            print("✓ Test de base: SUCCÈS")
        
        # Tester avec l'option --chi2
        print("\nTest avec --chi2:")
        result = subprocess.run(
            ["python3", analyse_script, "--chi2", temp_file, "/tmp/test.svg"],
            capture_output=True, text=True
        )
        print(result.stdout)
        
        # Tester avec l'option --details
        print("\nTest avec --details:")
        result = subprocess.run(
            ["python3", analyse_script, "--details", temp_file, "/tmp/test.svg"],
            capture_output=True, text=True
        )
        print(result.stdout)
        
        return result.returncode == 0
        
    except Exception as e:
        print(f"✗ Test script Python: ERREUR {e}")
        return False
    finally:
        os.unlink(temp_file)


def main():
    print("\n" + "=" * 70)
    print("TEST DU PROJET PLE - CLASH ROYALE MATCH-UPS")
    print("=" * 70)
    print()
    
    # Vérifier que le jar existe
    jar_path = os.path.join(SCRIPT_DIR, "target", "ple-projet.jar")
    if not os.path.exists(jar_path):
        print("ERREUR: Jar non trouvé. Lancez 'mvn test package' d'abord.")
        sys.exit(1)
    
    results = []
    
    # Test 1: Script Python
    results.append(("Script Python", test_analysis_script()))
    
    # Test 2: Pipeline échantillon (optionnel, peut être long)
    if input("\nLancer le test sur échantillon ? (y/N): ").lower() == 'y':
        results.append(("Pipeline échantillon", run_test_sample()))
    
    # Résumé
    print("\n" + "=" * 70)
    print("RÉSUMÉ DES TESTS")
    print("=" * 70)
    for name, success in results:
        status = "✓ PASS" if success else "✗ FAIL"
        print(f"{status}: {name}")
    
    all_passed = all(success for _, success in results)
    if all_passed:
        print("\n✓ TOUS LES TESTS ONT RÉUSSI")
        sys.exit(0)
    else:
        print("\n✗ CERTAINS TESTS ONT ÉCHOUÉ")
        sys.exit(1)


if __name__ == "__main__":
    main()
