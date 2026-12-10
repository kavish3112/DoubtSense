package com.example.ai

import com.example.data.local.ConceptDao
import com.example.data.model.ConceptNode
import com.example.data.model.ConceptRelationship
import java.util.Locale

/**
 * Manages DoubtSense 2.0's directed prerequisite knowledge graph across Mathematics,
 * Computer Science / Machine Learning, Biology, Physics, and Chemistry.
 */
object KnowledgeGraphManager {

    val SEED_NODES: List<ConceptNode> = listOf(
        // Mathematics & Machine Learning
        ConceptNode(
            conceptId = "functions_limits",
            title = "Functions & Limits",
            subject = "Mathematics",
            summary = "How outputs vary continuously with inputs and approach limiting values.",
            keywords = "function,limit,continuity,rate of change",
            difficultyLevel = 1
        ),
        ConceptNode(
            conceptId = "differentiation",
            title = "Differentiation & Derivatives",
            subject = "Mathematics",
            summary = "Instantaneous rate of change (slope of tangent) measuring how a function responds to small input changes.",
            keywords = "derivative,derivatives,differentiation,slope,tangent,dy/dx",
            difficultyLevel = 2
        ),
        ConceptNode(
            conceptId = "chain_rule",
            title = "Chain Rule",
            subject = "Mathematics",
            summary = "Rule for differentiating composite functions: d/dx f(g(x)) = f'(g(x)) * g'(x).",
            keywords = "chain rule,composite function,composite derivative",
            difficultyLevel = 3
        ),
        ConceptNode(
            conceptId = "partial_derivatives",
            title = "Partial Derivatives & Gradients",
            subject = "Mathematics",
            summary = "Multi-variable derivatives combining into the gradient vector pointing along steepest ascent.",
            keywords = "partial derivative,gradient,gradients,jacobian,multivariable",
            difficultyLevel = 3
        ),
        ConceptNode(
            conceptId = "gradient_descent",
            title = "Gradient Descent",
            subject = "Machine Learning",
            summary = "Iterative optimization moving parameters opposite to the loss gradient to minimize error.",
            keywords = "gradient descent,learning rate,loss function,optimization,minimize loss",
            difficultyLevel = 4
        ),
        ConceptNode(
            conceptId = "backpropagation",
            title = "Backpropagation",
            subject = "Machine Learning",
            summary = "Efficiently computes layer-by-layer neural network loss gradients via the calculus chain rule.",
            keywords = "backpropagation,backprop,neural network gradients,vanishing gradient",
            difficultyLevel = 5
        ),
        ConceptNode(
            conceptId = "activation_functions",
            title = "Activation Functions",
            subject = "Machine Learning",
            summary = "Non-linear functions (ReLU, Sigmoid, Tanh, Softmax) enabling neural networks to learn complex patterns.",
            keywords = "activation function,activation functions,relu,sigmoid,softmax,tanh,non-linearity",
            difficultyLevel = 3
        ),
        ConceptNode(
            conceptId = "conditional_probability",
            title = "Conditional Probability",
            subject = "Mathematics",
            summary = "Probability of event A given event B has occurred: P(A|B) = P(A and B) / P(B).",
            keywords = "conditional probability,prior,posterior,likelihood",
            difficultyLevel = 2
        ),
        ConceptNode(
            conceptId = "bayes_theorem",
            title = "Bayes' Theorem",
            subject = "Mathematics",
            summary = "Updates prior belief P(A) to posterior P(A|B) after observing evidence B.",
            keywords = "bayes,bayes theorem,bayesian inference",
            difficultyLevel = 3
        ),
        ConceptNode(
            conceptId = "decision_trees",
            title = "Decision Trees",
            subject = "Machine Learning",
            summary = "Tree-structured classifier/regressor splitting features recursively by impurity reduction.",
            keywords = "decision tree,decision trees,gini,information gain",
            difficultyLevel = 2
        ),
        ConceptNode(
            conceptId = "bagging",
            title = "Bootstrap Aggregating (Bagging)",
            subject = "Machine Learning",
            summary = "Trains parallel predictors on bootstrap samples and aggregates votes to lower variance.",
            keywords = "bagging,bootstrap aggregating,ensemble voting,overfitting",
            difficultyLevel = 3
        ),
        ConceptNode(
            conceptId = "random_forest",
            title = "Random Forest",
            subject = "Machine Learning",
            summary = "Ensemble of decorrelated decision trees trained via bagging + random feature subsets.",
            keywords = "random forest,forest ensemble,tree voting",
            difficultyLevel = 4
        ),
        ConceptNode(
            conceptId = "matrix_multiplication",
            title = "Linear Algebra & Matrices",
            subject = "Mathematics",
            summary = "Linear transformations represented by matrices acting on vectors.",
            keywords = "matrix,matrices,vector,linear transformation,dot product",
            difficultyLevel = 2
        ),
        ConceptNode(
            conceptId = "eigenvalues",
            title = "Eigenvalues & Eigenvectors",
            subject = "Mathematics",
            summary = "Directions preserved by a linear transformation scaled by factor lambda (Av = lambda v).",
            keywords = "eigenvalue,eigenvector,eigenvalues,eigenvectors",
            difficultyLevel = 4
        ),

        // Computer Science
        ConceptNode(
            conceptId = "recursion",
            title = "Recursion & Stack Frames",
            subject = "Computer Science",
            summary = "Function calling itself on smaller subproblems toward a base case using the call stack.",
            keywords = "recursion,recursive,base case,call stack",
            difficultyLevel = 2
        ),
        ConceptNode(
            conceptId = "asymptotic_complexity",
            title = "Big-O Complexity",
            subject = "Computer Science",
            summary = "Describes upper-bound growth rate of runtime or memory as input size n scales.",
            keywords = "big o,complexity,o(n log n),time complexity,space complexity",
            difficultyLevel = 2
        ),
        ConceptNode(
            conceptId = "quicksort_mergesort",
            title = "Divide & Conquer Sorting",
            subject = "Computer Science",
            summary = "Quicksort and Merge Sort recursively partition inputs into subarrays and combine results.",
            keywords = "quicksort,merge sort,sorting,partition,pivot",
            difficultyLevel = 3
        ),
        ConceptNode(
            conceptId = "hash_tables",
            title = "Hash Tables & Collisions",
            subject = "Computer Science",
            summary = "Maps keys via hash functions to buckets for average O(1) lookup with collision resolution.",
            keywords = "hash table,hashmap,hash function,collision",
            difficultyLevel = 3
        ),
        ConceptNode(
            conceptId = "tcp_udp",
            title = "TCP vs UDP Transport",
            subject = "Computer Science",
            summary = "TCP guarantees reliable ordered delivery; UDP trades guarantees for minimal latency.",
            keywords = "tcp,udp,packet loss,3-way handshake,retransmission",
            difficultyLevel = 3
        ),

        // Biology
        ConceptNode(
            conceptId = "cell_membranes",
            title = "Semipermeable Cell Membranes",
            subject = "Biology",
            summary = "Phospholipid bilayers selectively regulating ion and solvent transport across cells.",
            keywords = "membrane,semipermeable,phospholipid,transport",
            difficultyLevel = 1
        ),
        ConceptNode(
            conceptId = "osmosis",
            title = "Osmosis & Tonicity",
            subject = "Biology",
            summary = "Passive water diffusion across semipermeable membranes from lower to higher solute concentration.",
            keywords = "osmosis,tonicity,hypotonic,hypertonic,isotonic",
            difficultyLevel = 2
        ),
        ConceptNode(
            conceptId = "proton_gradient",
            title = "Electrochemical Proton Gradient",
            subject = "Biology",
            summary = "Potential energy stored by unequal H+ proton concentration and charge across a membrane.",
            keywords = "proton gradient,h+ gradient,electron transport chain,chemiosmosis",
            difficultyLevel = 3
        ),
        ConceptNode(
            conceptId = "atp_synthase",
            title = "ATP Synthase",
            subject = "Biology",
            summary = "Rotary enzyme complex driven by proton flow to phosphorylate ADP into ATP.",
            keywords = "atp synthase,atp synthesis,oxidative phosphorylation",
            difficultyLevel = 4
        ),
        ConceptNode(
            conceptId = "photosynthesis",
            title = "Photosynthesis & Calvin Cycle",
            subject = "Biology",
            summary = "Light reactions generate ATP/NADPH so the Calvin cycle fixes CO2 into glucose.",
            keywords = "photosynthesis,calvin cycle,chloroplast,rubisco",
            difficultyLevel = 3
        ),

        // Physics & Chemistry
        ConceptNode(
            conceptId = "thermal_expansion",
            title = "Thermal Expansion & Density",
            subject = "Physics",
            summary = "Heating expands fluid volume, lowering mass density rho = m / V.",
            keywords = "thermal expansion,density,warm air",
            difficultyLevel = 1
        ),
        ConceptNode(
            conceptId = "convection_buoyancy",
            title = "Convection & Buoyancy",
            subject = "Physics",
            summary = "Cooler denser fluid sinks beneath warmer less dense pockets, lifting them upward.",
            keywords = "convection,buoyancy,warm air rise,archimedes",
            difficultyLevel = 2
        ),
        ConceptNode(
            conceptId = "chemical_equilibrium",
            title = "Dynamic Chemical Equilibrium",
            subject = "Chemistry",
            summary = "Forward and reverse reaction rates equalize while macroscopic concentrations stay constant.",
            keywords = "chemical equilibrium,reaction rate,le chatelier,reversible reaction",
            difficultyLevel = 3
        )
    )

    // Directed prerequisite -> dependent edges
    val SEED_EDGES: List<ConceptRelationship> = listOf(
        ConceptRelationship("functions_limits", "differentiation", 1.0f),
        ConceptRelationship("differentiation", "chain_rule", 1.0f),
        ConceptRelationship("differentiation", "partial_derivatives", 0.95f),
        ConceptRelationship("partial_derivatives", "gradient_descent", 1.0f),
        ConceptRelationship("differentiation", "gradient_descent", 0.9f),
        ConceptRelationship("chain_rule", "backpropagation", 1.0f),
        ConceptRelationship("gradient_descent", "backpropagation", 1.0f),
        ConceptRelationship("activation_functions", "backpropagation", 0.9f),
        ConceptRelationship("differentiation", "backpropagation", 0.85f),
        ConceptRelationship("conditional_probability", "bayes_theorem", 1.0f),
        ConceptRelationship("decision_trees", "bagging", 1.0f),
        ConceptRelationship("bagging", "random_forest", 1.0f),
        ConceptRelationship("decision_trees", "random_forest", 0.9f),
        ConceptRelationship("matrix_multiplication", "eigenvalues", 1.0f),
        ConceptRelationship("recursion", "quicksort_mergesort", 1.0f),
        ConceptRelationship("asymptotic_complexity", "quicksort_mergesort", 0.95f),
        ConceptRelationship("asymptotic_complexity", "hash_tables", 0.85f),
        ConceptRelationship("cell_membranes", "osmosis", 1.0f),
        ConceptRelationship("cell_membranes", "proton_gradient", 0.85f),
        ConceptRelationship("proton_gradient", "atp_synthase", 1.0f),
        ConceptRelationship("proton_gradient", "photosynthesis", 0.8f),
        ConceptRelationship("thermal_expansion", "convection_buoyancy", 1.0f)
    )

    suspend fun ensureSeeded(conceptDao: ConceptDao) {
        if (conceptDao.getNodeCount() < SEED_NODES.size) {
            conceptDao.insertNodes(SEED_NODES)
            conceptDao.insertRelationships(SEED_EDGES)
        }
    }

    /**
     * Resolves matching graph concept IDs from transcript/topic/mainConcept/importantConcepts text.
     */
    fun matchConceptIds(
        queryOrTopic: String,
        extraConcepts: List<String> = emptyList(),
        nodes: List<ConceptNode> = SEED_NODES
    ): List<String> {
        val searchText = (listOf(queryOrTopic) + extraConcepts).joinToString(" ").lowercase(Locale.US)
        if (searchText.isBlank()) return emptyList()

        return nodes.mapNotNull { node ->
            var score = 0
            if (searchText.contains(node.title.lowercase(Locale.US))) score += 5
            if (searchText.contains(node.conceptId.replace("_", " "))) score += 5
            val kwMatches = node.keywords.split(",")
                .map { it.trim().lowercase(Locale.US) }
                .count { kw -> kw.isNotBlank() && searchText.contains(kw) }
            score += kwMatches * 3
            if (score > 0) node.conceptId to score else null
        }.sortedByDescending { it.second }.map { it.first }
    }

    /**
     * Traverses prerequisite edges upstream up to [maxDepth] safely (cycle-resistant).
     * Ordered nearest prerequisite -> deeper foundational prerequisite.
     */
    fun findPrerequisitesInGraph(
        conceptId: String,
        nodes: List<ConceptNode> = SEED_NODES,
        edges: List<ConceptRelationship> = SEED_EDGES,
        maxDepth: Int = 3
    ): List<ConceptNode> {
        val nodeMap = nodes.associateBy { it.conceptId }
        val visited = mutableSetOf(conceptId)
        val ordered = mutableListOf<ConceptNode>()
        var frontier = listOf(conceptId)
        var depth = 0

        while (frontier.isNotEmpty() && depth < maxDepth) {
            val nextFrontier = mutableListOf<String>()
            for (curr in frontier) {
                val incoming = edges
                    .filter { it.dependentConceptId == curr }
                    .sortedByDescending { it.strength }
                for (edge in incoming) {
                    if (visited.add(edge.prerequisiteConceptId)) {
                        nodeMap[edge.prerequisiteConceptId]?.let { node ->
                            ordered.add(node)
                            nextFrontier.add(node.conceptId)
                        }
                    }
                }
            }
            frontier = nextFrontier
            depth++
        }
        return ordered
    }

    suspend fun findPrerequisiteChain(
        conceptId: String,
        conceptDao: ConceptDao,
        maxDepth: Int = 3
    ): List<ConceptNode> {
        ensureSeeded(conceptDao)
        val allNodes = conceptDao.getAllNodesOnce()
        val allEdges = conceptDao.getAllRelationshipsOnce()
        return findPrerequisitesInGraph(conceptId, allNodes, allEdges, maxDepth)
    }
}
